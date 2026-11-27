package io.github.srvnt.settleup.web;

import io.github.srvnt.settleup.engine.Expense;
import io.github.srvnt.settleup.engine.Ledger;
import io.github.srvnt.settleup.engine.Money;
import io.github.srvnt.settleup.engine.Settler;
import io.github.srvnt.settleup.engine.Transfer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Same shape as the CLI's --format json output, plus the zero-sum groups. */
public record SettlementResponse(
        String strategy,
        String currency,
        String totalSpent,
        Map<String, String> balances,
        List<TransferBody> transfers,
        List<GroupBody> groups,
        int naiveTransferCount) {

    public record TransferBody(String from, String to, String amount) {
        static TransferBody of(Transfer t) {
            return new TransferBody(t.debtor(), t.creditor(), Money.format(t.amountCents()));
        }
    }

    public record GroupBody(List<String> members, List<TransferBody> transfers) {
    }

    public static SettlementResponse of(List<Expense> expenses, Settler.Strategy strategy, String currency) {
        var balances = Ledger.balances(expenses);
        var settlement = Settler.settle(balances, strategy);
        var formatted = new LinkedHashMap<String, String>();
        balances.forEach((name, cents) -> formatted.put(name, Money.format(cents)));
        long total = expenses.stream().mapToLong(Expense::amountCents).sum();
        return new SettlementResponse(
                Strategies.name(settlement.strategy()),
                currency,
                Money.format(total),
                formatted,
                settlement.transfers().stream().map(TransferBody::of).toList(),
                settlement.groups().stream()
                        .map(g -> new GroupBody(g.members(), g.transfers().stream().map(TransferBody::of).toList()))
                        .toList(),
                Ledger.pairwiseDebtCount(expenses));
    }
}
