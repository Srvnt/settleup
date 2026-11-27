package io.github.srvnt.settleup.trip;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Request and response bodies. Amounts travel as decimal strings ("12.50"), never JSON numbers. */
public final class TripDtos {

    private TripDtos() {
    }

    /** Field emptiness is checked by the engine so errors can name the row. */
    public record ExpenseBody(
            @Size(max = 200) String description,
            @Size(max = 100) String paidBy,
            @Size(max = 20) String amount,
            @Size(max = 2000) String splitBetween) {
    }

    public record TripRequest(
            @NotBlank @Size(max = 120) String name,
            @Pattern(regexp = "[A-Za-z]{3,4}", message = "must be a 3 or 4 letter currency code") String currency,
            @NotNull @Size(max = 500) List<@NotNull @Valid ExpenseBody> expenses,
            Long version) {
    }

    public record TripResponse(
            UUID id,
            String name,
            String currency,
            long version,
            Instant createdAt,
            Instant updatedAt,
            String totalSpent,
            List<ExpenseBody> expenses) {
    }

    public record TripSummary(
            UUID id, String name, String currency, long expenseCount, String totalSpent, Instant updatedAt) {
    }
}
