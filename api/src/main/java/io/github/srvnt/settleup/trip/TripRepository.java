package io.github.srvnt.settleup.trip;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface TripRepository extends JpaRepository<Trip, UUID> {

    /** Every lookup is scoped to the owner, so another user's trip is indistinguishable from a missing one. */
    @EntityGraph(attributePaths = "expenses")
    Optional<Trip> findByIdAndOwnerId(UUID id, String ownerId);

    @Query("""
            select new io.github.srvnt.settleup.trip.TripRepository$SummaryRow(
                t.id, t.name, t.currency, count(e), coalesce(sum(e.amountCents), 0), t.updatedAt)
            from Trip t left join t.expenses e
            where t.ownerId = :ownerId
            group by t.id, t.name, t.currency, t.updatedAt
            order by t.updatedAt desc
            """)
    List<SummaryRow> findSummaries(String ownerId);

    record SummaryRow(UUID id, String name, String currency, Long expenseCount, Long totalCents, Instant updatedAt) {
    }
}
