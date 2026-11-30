package io.github.srvnt.settleup.web;

import io.github.srvnt.settleup.trip.TripDtos.ExpenseBody;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SettlementController {

    public record SettleRequest(
            @Pattern(regexp = "[A-Za-z]{3,4}", message = "must be a 3 or 4 letter currency code") String currency,
            String strategy,
            @NotNull @Size(max = 500) List<@NotNull @Valid ExpenseBody> expenses) {
    }

    @PostMapping("/api/settlement")
    public SettlementResponse settle(@Valid @RequestBody SettleRequest request) {
        return SettlementResponse.of(ExpenseBody.parseAll(request.expenses()),
                RequestParams.strategy(request.strategy()), RequestParams.currency(request.currency()));
    }
}
