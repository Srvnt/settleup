package io.github.srvnt.settleup.engine;

import java.util.HashMap;
import java.util.List;
import java.util.SortedMap;
import java.util.TreeMap;

/** Turns expenses into one net balance per person. Positive means they are owed money. */
public final class Ledger {

    private Ledger() {
    }

    public static SortedMap<String, Long> balances(List<Expense> expenses) {
        var balances = new TreeMap<String, Long>();
        for (Expense e : expenses) {
            balances.merge(e.paidBy(), e.amountCents(), Long::sum);
            e.shares().forEach((person, share) -> balances.merge(person, -share, Long::sum));
        }
        return balances;
    }

    /** Transfers needed if everyone repaid each payer directly, netting only within each pair. */
    public static int pairwiseDebtCount(List<Expense> expenses) {
        record Pair(String a, String b) {
        }
        var owed = new HashMap<Pair, Long>();
        for (Expense e : expenses) {
            e.shares().forEach((person, share) -> {
                if (person.equals(e.paidBy()) || share == 0) {
                    return;
                }
                boolean personFirst = person.compareTo(e.paidBy()) < 0;
                var pair = personFirst ? new Pair(person, e.paidBy()) : new Pair(e.paidBy(), person);
                owed.merge(pair, personFirst ? share : -share, Long::sum);
            });
        }
        return (int) owed.values().stream().filter(v -> v != 0).count();
    }
}
