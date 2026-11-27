package io.github.srvnt.settleup.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.srvnt.settleup.engine.Settler.Strategy;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class SettlerTest {

    @Test
    void exactBeatsGreedyWhenGroupsHide() {
        // {B, D} and {A, C, E} are separate zero-sum groups: 1 + 2 = 3 transfers. Greedy needs 4.
        Map<String, Long> balances = Map.of("A", 1200L, "B", -900L, "C", -800L, "D", 900L, "E", -400L);
        var exact = Settler.settle(balances, Strategy.EXACT);
        assertThat(exact.transfers()).hasSize(3);
        assertThat(exact.groups()).extracting(Settler.Group::members)
                .containsExactlyInAnyOrder(List.of("B", "D"), List.of("A", "C", "E"));
        assertThat(Settler.settle(balances, Strategy.GREEDY).transfers()).hasSize(4);
        assertSettles(balances, exact.transfers());
    }

    @Test
    void matchesThePythonReferenceExactly() throws IOException {
        JsonNode cases;
        try (InputStream in = getClass().getResourceAsStream("/settlement-fixtures.json")) {
            cases = JsonMapper.builder().build().readTree(in);
        }
        assertThat(cases.size()).isGreaterThan(100);
        for (JsonNode c : cases) {
            var balances = new LinkedHashMap<String, Long>();
            c.get("balances").properties().forEach(e -> balances.put(e.getKey(), e.getValue().asLong()));
            for (Strategy strategy : List.of(Strategy.EXACT, Strategy.GREEDY)) {
                var expected = new ArrayList<Transfer>();
                for (JsonNode t : c.get(strategy.name().toLowerCase())) {
                    expected.add(new Transfer(t.get(0).asString(), t.get(1).asString(), t.get(2).asLong()));
                }
                assertThat(Settler.settle(balances, strategy).transfers())
                        .as("%s on %s", strategy, balances)
                        .containsExactlyElementsOf(expected);
            }
        }
    }

    @Test
    void propertiesOnRandomInputs() {
        var rng = new Random(7);
        for (int run = 0; run < 200; run++) {
            var balances = randomBalances(rng, 1 + rng.nextInt(12));
            long nonzero = balances.values().stream().filter(v -> v != 0).count();
            var exact = Settler.settle(balances, Strategy.EXACT).transfers();
            var greedy = Settler.settle(balances, Strategy.GREEDY).transfers();
            assertSettles(balances, exact);
            assertSettles(balances, greedy);
            assertThat(exact.size()).isLessThanOrEqualTo(greedy.size());
            assertThat((long) greedy.size()).isLessThanOrEqualTo(Math.max(nonzero - 1, 0));
            for (Transfer t : exact) {
                assertThat(balances.get(t.debtor())).isNegative();
                assertThat(balances.get(t.creditor())).isPositive();
            }
        }
    }

    @Test
    void autoFallsBackToGreedyForLargeGroups() {
        var balances = randomBalances(new Random(3), 40);
        var settlement = Settler.settle(balances, Strategy.AUTO);
        assertThat(settlement.strategy()).isEqualTo(Strategy.GREEDY);
        assertSettles(balances, settlement.transfers());
    }

    @Test
    void rejectsUnbalancedInput() {
        assertThatThrownBy(() -> Settler.settle(Map.of("A", 100L, "B", -50L), Strategy.AUTO))
                .hasMessageContaining("sum to zero");
    }

    private static Map<String, Long> randomBalances(Random rng, int n) {
        var balances = new LinkedHashMap<String, Long>();
        long sum = 0;
        for (int i = 0; i < n - 1; i++) {
            long v = (rng.nextInt(41) - 20) * 100L;
            balances.put("p%02d".formatted(i), v);
            sum += v;
        }
        balances.put("p%02d".formatted(n - 1), -sum);
        return balances;
    }

    private static void assertSettles(Map<String, Long> balances, List<Transfer> transfers) {
        var after = new HashMap<>(balances);
        for (Transfer t : transfers) {
            after.merge(t.debtor(), t.amountCents(), Long::sum);
            after.merge(t.creditor(), -t.amountCents(), Long::sum);
        }
        assertThat(after.values()).allMatch(v -> v == 0);
    }
}
