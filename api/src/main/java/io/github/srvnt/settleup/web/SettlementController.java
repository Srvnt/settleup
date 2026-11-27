package io.github.srvnt.settleup.web;

import io.github.srvnt.settleup.engine.ExpenseParser;
import io.github.srvnt.settleup.engine.ExpenseParser.RawExpense;
import io.github.srvnt.settleup.trip.TripDtos.ExpenseBody;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Locale;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Public, stateless: settle a list of expenses without saving anything or logging in. */
@RestController
public class SettlementController {

    public record SettleRequest(
            @Pattern(regexp = "[A-Za-z]{3,4}", message = "must be a 3 or 4 letter currency code") String currency,
            String strategy,
            @NotNull @Size(max = 500) List<@NotNull @Valid ExpenseBody> expenses) {
    }

    @PostMapping("/api/settlement")
    public SettlementResponse settle(@Valid @RequestBody SettleRequest request) {
        var result = ExpenseParser.parse(request.expenses().stream()
                .map(b -> new RawExpense(b.description(), b.paidBy(), b.amount(), b.splitBetween()))
                .toList());
        if (!result.ok()) {
            throw new InvalidExpensesException(result.errors());
        }
        String currency = request.currency() == null ? "EUR" : request.currency().toUpperCase(Locale.ROOT);
        var strategy = Strategies.parse(request.strategy() == null ? "auto" : request.strategy());
        return SettlementResponse.of(result.expenses(), strategy, currency);
    }
}
