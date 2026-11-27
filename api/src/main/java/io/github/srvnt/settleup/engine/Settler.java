package io.github.srvnt.settleup.engine;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Finds transfers that bring every balance to zero.
 *
 * <p>A group of k people whose balances sum to zero settles in k - 1 transfers
 * and never fewer, so the minimum number of transfers is
 * {@code people - (max number of disjoint zero-sum groups)}. Maximising the
 * groups is NP-hard; {@link Strategy#EXACT} solves it with an O(2^n * n)
 * bitmask DP, {@link Strategy#GREEDY} is the fast heuristic.
 */
public final class Settler {

    public static final int EXACT_LIMIT = 16;

    public enum Strategy { AUTO, EXACT, GREEDY }

    /** A zero-sum group found by the exact solver and the transfers that settle it. */
    public record Group(List<String> members, List<Transfer> transfers) {
    }

    /** {@code groups} is empty for the greedy strategy. */
    public record Settlement(Strategy strategy, List<Transfer> transfers, List<Group> groups) {
    }

    private record Balance(String name, long cents) {
    }

    private Settler() {
    }

    public static Settlement settle(Map<String, Long> balances, Strategy strategy) {
        long total = balances.values().stream().mapToLong(Long::longValue).sum();
        if (total != 0) {
            throw new IllegalArgumentException("balances must sum to zero, got %d cents".formatted(total));
        }
        List<Balance> nonzero = balances.entrySet().stream()
                .filter(e -> e.getValue() != 0)
                .map(e -> new Balance(e.getKey(), e.getValue()))
                .sorted(Comparator.comparing(Balance::name))
                .toList();
        Strategy used = strategy == Strategy.GREEDY || (strategy == Strategy.AUTO && nonzero.size() > EXACT_LIMIT)
                ? Strategy.GREEDY : Strategy.EXACT;
        if (used == Strategy.EXACT && nonzero.size() > 24) {
            throw new IllegalArgumentException("too many people for the exact solver; use greedy");
        }
        if (used == Strategy.GREEDY) {
            return new Settlement(used, sorted(greedy(nonzero)), List.of());
        }
        List<Group> groups = exact(nonzero);
        List<Transfer> all = groups.stream().flatMap(g -> g.transfers().stream()).toList();
        return new Settlement(used, sorted(all), groups);
    }

    /** Largest creditor meets largest debtor; ties broken by name. At most n - 1 transfers. */
    private static List<Transfer> greedy(List<Balance> balances) {
        var creditors = new ArrayList<Balance>();
        var debtors = new ArrayList<Balance>();
        for (Balance b : balances) {
            if (b.cents() > 0) {
                creditors.add(b);
            } else if (b.cents() < 0) {
                debtors.add(new Balance(b.name(), -b.cents()));
            }
        }
        var transfers = new ArrayList<Transfer>();
        while (!creditors.isEmpty() && !debtors.isEmpty()) {
            Balance c = takeLargest(creditors);
            Balance d = takeLargest(debtors);
            long amount = Math.min(c.cents(), d.cents());
            transfers.add(new Transfer(d.name(), c.name(), amount));
            if (c.cents() > amount) {
                creditors.add(new Balance(c.name(), c.cents() - amount));
            }
            if (d.cents() > amount) {
                debtors.add(new Balance(d.name(), d.cents() - amount));
            }
        }
        return transfers;
    }

    private static Balance takeLargest(List<Balance> list) {
        int best = 0;
        for (int i = 1; i < list.size(); i++) {
            Balance a = list.get(i);
            Balance b = list.get(best);
            if (a.cents() > b.cents() || (a.cents() == b.cents() && a.name().compareTo(b.name()) < 0)) {
                best = i;
            }
        }
        return list.remove(best);
    }

    private static List<Group> exact(List<Balance> balances) {
        int n = balances.size();
        if (n == 0) {
            return List.of();
        }
        int size = 1 << n;
        long[] sums = new long[size];
        for (int mask = 1; mask < size; mask++) {
            int low = mask & -mask;
            sums[mask] = sums[mask ^ low] + balances.get(Integer.numberOfTrailingZeros(low)).cents();
        }
        // groups[mask]: most zero-sum groups along a chain of subsets ending at mask.
        // via[mask]: the person removed to reach the best parent subset.
        byte[] groups = new byte[size];
        int[] via = new int[size];
        for (int mask = 1; mask < size; mask++) {
            int best = -1;
            int bestBit = 0;
            for (int rest = mask; rest != 0; rest &= rest - 1) {
                int bit = rest & -rest;
                if (groups[mask ^ bit] > best) {
                    best = groups[mask ^ bit];
                    bestBit = bit;
                }
            }
            groups[mask] = (byte) (best + (sums[mask] == 0 ? 1 : 0));
            via[mask] = bestBit;
        }
        // Walk the optimal chain back; zero-sum masks on it are the cut points.
        var cuts = new ArrayList<Integer>();
        for (int mask = size - 1; mask != 0; mask ^= via[mask]) {
            if (sums[mask] == 0) {
                cuts.add(mask);
            }
        }
        cuts.add(0);
        var result = new ArrayList<Group>();
        for (int k = 0; k + 1 < cuts.size(); k++) {
            int group = cuts.get(k) ^ cuts.get(k + 1);
            var members = new ArrayList<Balance>();
            for (int i = 0; i < n; i++) {
                if ((group >> i & 1) == 1) {
                    members.add(balances.get(i));
                }
            }
            result.add(new Group(members.stream().map(Balance::name).toList(), sorted(greedy(members))));
        }
        return result;
    }

    private static List<Transfer> sorted(List<Transfer> transfers) {
        return transfers.stream().sorted().toList();
    }
}
