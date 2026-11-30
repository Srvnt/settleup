package io.github.srvnt.settleup.trip;

import io.github.srvnt.settleup.engine.Expense;
import io.github.srvnt.settleup.engine.Money;
import io.github.srvnt.settleup.engine.Settler;
import io.github.srvnt.settleup.trip.TripDtos.ExpenseBody;
import io.github.srvnt.settleup.trip.TripDtos.TripRequest;
import io.github.srvnt.settleup.trip.TripDtos.TripResponse;
import io.github.srvnt.settleup.trip.TripDtos.TripSummary;
import io.github.srvnt.settleup.web.RequestParams;
import io.github.srvnt.settleup.web.SettlementResponse;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class TripService {

    private final TripRepository trips;
    private final Clock clock;

    public TripService(TripRepository trips, Clock clock) {
        this.trips = trips;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<TripSummary> list(String ownerId) {
        return trips.findSummaries(ownerId).stream()
                .map(r -> new TripSummary(r.id(), r.name(), r.currency(), r.expenseCount(),
                        Money.format(r.totalCents()), r.updatedAt()))
                .toList();
    }

    @Transactional(readOnly = true)
    public TripResponse get(String ownerId, UUID id) {
        return toResponse(find(ownerId, id));
    }

    public TripResponse create(String ownerId, TripRequest request) {
        return save(new Trip(ownerId, clock.instant()), request);
    }

    public TripResponse update(String ownerId, UUID id, TripRequest request) {
        Trip trip = find(ownerId, id);
        if (request.version() != null && !request.version().equals(trip.getVersion())) {
            throw new VersionConflictException(request.version(), trip.getVersion());
        }
        return save(trip, request);
    }

    public void delete(String ownerId, UUID id) {
        trips.delete(find(ownerId, id));
    }

    @Transactional(readOnly = true)
    public SettlementResponse settlement(String ownerId, UUID id, Settler.Strategy strategy) {
        Trip trip = find(ownerId, id);
        return SettlementResponse.of(ExpenseBody.parseAll(bodies(trip)), strategy, trip.getCurrency());
    }

    private Trip find(String ownerId, UUID id) {
        return trips.findByIdAndOwnerId(id, ownerId).orElseThrow(() -> new TripNotFoundException(id));
    }

    private TripResponse save(Trip trip, TripRequest request) {
        List<ExpenseBody> bodies = request.expenses();
        List<Expense> parsed = ExpenseBody.parseAll(bodies);
        List<TripExpense> expenses = IntStream.range(0, parsed.size())
                .mapToObj(i -> new TripExpense(parsed.get(i), bodies.get(i).splitBetween().strip()))
                .toList();
        trip.update(request.name().strip(), RequestParams.currency(request.currency()), expenses, clock.instant());
        return toResponse(trips.saveAndFlush(trip));
    }

    private static List<ExpenseBody> bodies(Trip trip) {
        return trip.getExpenses().stream().map(TripExpense::toBody).toList();
    }

    private static TripResponse toResponse(Trip trip) {
        long total = trip.getExpenses().stream().mapToLong(TripExpense::getAmountCents).sum();
        return new TripResponse(trip.getId(), trip.getName(), trip.getCurrency(), trip.getVersion(),
                trip.getCreatedAt(), trip.getUpdatedAt(), Money.format(total), bodies(trip));
    }
}
