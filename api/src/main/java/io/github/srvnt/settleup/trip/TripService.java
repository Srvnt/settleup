package io.github.srvnt.settleup.trip;

import io.github.srvnt.settleup.engine.Expense;
import io.github.srvnt.settleup.engine.ExpenseParser;
import io.github.srvnt.settleup.engine.ExpenseParser.RawExpense;
import io.github.srvnt.settleup.engine.Money;
import io.github.srvnt.settleup.engine.Settler;
import io.github.srvnt.settleup.trip.TripDtos.ExpenseBody;
import io.github.srvnt.settleup.trip.TripDtos.TripRequest;
import io.github.srvnt.settleup.trip.TripDtos.TripResponse;
import io.github.srvnt.settleup.trip.TripDtos.TripSummary;
import io.github.srvnt.settleup.web.InvalidExpensesException;
import io.github.srvnt.settleup.web.SettlementResponse;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class TripService {

    private static final String DEFAULT_CURRENCY = "EUR";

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
        List<Expense> expenses = validate(request.expenses());
        Instant now = clock.instant();
        Trip trip = new Trip(ownerId, now);
        trip.update(request.name().strip(), currency(request), toEntities(request.expenses(), expenses), now);
        return toResponse(trips.saveAndFlush(trip));
    }

    public TripResponse update(String ownerId, UUID id, TripRequest request) {
        Trip trip = find(ownerId, id);
        if (request.version() != null && !request.version().equals(trip.getVersion())) {
            throw new VersionConflictException(request.version(), trip.getVersion());
        }
        List<Expense> expenses = validate(request.expenses());
        trip.update(request.name().strip(), currency(request), toEntities(request.expenses(), expenses), clock.instant());
        return toResponse(trips.saveAndFlush(trip));
    }

    public void delete(String ownerId, UUID id) {
        trips.delete(find(ownerId, id));
    }

    @Transactional(readOnly = true)
    public SettlementResponse settlement(String ownerId, UUID id, Settler.Strategy strategy) {
        Trip trip = find(ownerId, id);
        List<RawExpense> raw = trip.getExpenses().stream()
                .map(e -> new RawExpense(e.getDescription(), e.getPaidBy(), Money.format(e.getAmountCents()),
                        e.getSplitBetween()))
                .toList();
        return SettlementResponse.of(validate(raw, true), strategy, trip.getCurrency());
    }

    private Trip find(String ownerId, UUID id) {
        return trips.findByIdAndOwnerId(id, ownerId).orElseThrow(() -> new TripNotFoundException(id));
    }

    private static List<Expense> validate(List<ExpenseBody> bodies) {
        return validate(bodies.stream()
                .map(b -> new RawExpense(b.description(), b.paidBy(), b.amount(), b.splitBetween()))
                .toList(), false);
    }

    static List<Expense> validate(List<RawExpense> raw, boolean stored) {
        ExpenseParser.Result result = ExpenseParser.parse(raw);
        if (!result.ok()) {
            if (stored) {
                throw new IllegalStateException("stored expenses no longer validate: " + result.errors());
            }
            throw new InvalidExpensesException(result.errors());
        }
        return result.expenses();
    }

    private static List<TripExpense> toEntities(List<ExpenseBody> bodies, List<Expense> parsed) {
        return java.util.stream.IntStream.range(0, bodies.size())
                .mapToObj(i -> new TripExpense(parsed.get(i).description(), parsed.get(i).paidBy(),
                        parsed.get(i).amountCents(), bodies.get(i).splitBetween().strip()))
                .toList();
    }

    private static String currency(TripRequest request) {
        return request.currency() == null ? DEFAULT_CURRENCY : request.currency().toUpperCase(Locale.ROOT);
    }

    private static TripResponse toResponse(Trip trip) {
        List<ExpenseBody> expenses = trip.getExpenses().stream()
                .map(e -> new ExpenseBody(e.getDescription(), e.getPaidBy(), Money.format(e.getAmountCents()),
                        e.getSplitBetween()))
                .toList();
        long total = trip.getExpenses().stream().mapToLong(TripExpense::getAmountCents).sum();
        return new TripResponse(trip.getId(), trip.getName(), trip.getCurrency(), trip.getVersion(),
                trip.getCreatedAt(), trip.getUpdatedAt(), Money.format(total), expenses);
    }
}
