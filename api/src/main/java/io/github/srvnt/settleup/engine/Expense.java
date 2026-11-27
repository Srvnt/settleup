package io.github.srvnt.settleup.engine;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.SequencedMap;

/** One shared purchase. {@code shares} maps each participant to the cents they owe. */
public record Expense(String description, String paidBy, long amountCents, SequencedMap<String, Long> shares) {

    public Expense {
        if (amountCents < 0) {
            throw new IllegalArgumentException("amount must not be negative");
        }
        if (shares.isEmpty()) {
            throw new IllegalArgumentException("an expense needs at least one participant");
        }
        long sum = shares.values().stream().mapToLong(Long::longValue).sum();
        if (sum != amountCents) {
            throw new IllegalArgumentException(
                    "shares sum to %d cents but the amount is %d cents".formatted(sum, amountCents));
        }
        shares = Collections.unmodifiableSequencedMap(new LinkedHashMap<>(shares));
    }
}
