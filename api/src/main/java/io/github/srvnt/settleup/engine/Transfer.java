package io.github.srvnt.settleup.engine;

import java.util.Comparator;

public record Transfer(String debtor, String creditor, long amountCents) implements Comparable<Transfer> {

    private static final Comparator<Transfer> ORDER = Comparator.comparing(Transfer::debtor)
            .thenComparing(Transfer::creditor).thenComparingLong(Transfer::amountCents);

    public Transfer {
        if (amountCents <= 0) {
            throw new IllegalArgumentException("transfer amount must be positive");
        }
        if (debtor.equals(creditor)) {
            throw new IllegalArgumentException("cannot transfer money to yourself");
        }
    }

    @Override
    public int compareTo(Transfer other) {
        return ORDER.compare(this, other);
    }
}
