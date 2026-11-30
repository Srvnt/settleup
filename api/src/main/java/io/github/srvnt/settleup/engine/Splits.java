package io.github.srvnt.settleup.engine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.SequencedMap;

public final class Splits {

    private Splits() {
    }

    public static SequencedMap<String, Long> weighted(long amountCents, SequencedMap<String, Integer> weights) {
        if (weights.isEmpty()) {
            throw new InvalidInputException("cannot split between zero participants");
        }
        long totalWeight = weights.values().stream().mapToLong(Integer::longValue).sum();
        record Remainder(long value, int index, String name) {
        }
        var shares = new LinkedHashMap<String, Long>();
        var remainders = new ArrayList<Remainder>();
        int index = 0;
        long assigned = 0;
        for (var entry : weights.entrySet()) {
            long product = Math.multiplyExact(amountCents, entry.getValue().longValue());
            long quotient = product / totalWeight;
            shares.put(entry.getKey(), quotient);
            remainders.add(new Remainder(product - quotient * totalWeight, index++, entry.getKey()));
            assigned += quotient;
        }
        remainders.sort(Comparator.comparingLong(Remainder::value).reversed().thenComparingInt(Remainder::index));
        for (int k = 0; k < amountCents - assigned; k++) {
            shares.merge(remainders.get(k).name(), 1L, Long::sum);
        }
        return shares;
    }

    public static SequencedMap<String, Long> parse(String spec, long amountCents) {
        List<String> items = Arrays.stream(spec.split(";")).map(String::strip).filter(s -> !s.isEmpty()).toList();
        if (items.isEmpty()) {
            throw new InvalidInputException("Split between lists nobody");
        }
        var exact = new LinkedHashMap<String, Long>();
        var weights = new LinkedHashMap<String, Integer>();
        for (String item : items) {
            if (item.contains("=")) {
                var part = Part.of(item, '=');
                long cents;
                try {
                    cents = Money.parse(part.value());
                } catch (InvalidInputException e) {
                    throw new InvalidInputException("share for '%s': %s".formatted(part.name(), e.getMessage()));
                }
                exact.put(checkName(part.name(), exact, weights), cents);
            } else {
                var part = Part.of(item, '*');
                int weight = part.weight();
                weights.put(checkName(part.name(), exact, weights), weight);
            }
        }
        if (!exact.isEmpty() && !weights.isEmpty()) {
            throw new InvalidInputException(
                    "can't mix exact amounts (Name=12.00) with equal or weighted shares in one row");
        }
        if (!exact.isEmpty()) {
            long sum = exact.values().stream().mapToLong(Long::longValue).sum();
            if (sum != amountCents) {
                throw new InvalidInputException("exact shares add up to %s, but the amount is %s"
                        .formatted(Money.format(sum), Money.format(amountCents)));
            }
            return exact;
        }
        return weighted(amountCents, weights);
    }

    private record Part(String name, String value) {

        static Part of(String item, char separator) {
            int at = item.indexOf(separator);
            return at < 0 ? new Part(item, null) : new Part(item.substring(0, at).strip(), item.substring(at + 1).strip());
        }

        int weight() {
            if (value == null) {
                return 1;
            }
            if (!value.matches("\\d{1,6}") || Integer.parseInt(value) == 0) {
                throw new InvalidInputException(
                        "weight for '%s' must be a positive whole number, got '%s'".formatted(name, value));
            }
            return Integer.parseInt(value);
        }
    }

    private static String checkName(String name, SequencedMap<String, ?> a, SequencedMap<String, ?> b) {
        if (name.isEmpty()) {
            throw new InvalidInputException("a participant name is empty");
        }
        if (a.containsKey(name) || b.containsKey(name)) {
            throw new InvalidInputException("'%s' is listed twice".formatted(name));
        }
        return name;
    }
}
