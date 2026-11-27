package io.github.srvnt.settleup.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SplitsTest {

    @Test
    void leftoverCentsGoToTheFirstListed() {
        assertThat(Splits.parse("A;B;C", 1000)).containsExactly(
                Map.entry("A", 334L), Map.entry("B", 333L), Map.entry("C", 333L));
        assertThat(Splits.parse("C;B;A", 1000)).containsExactly(
                Map.entry("C", 334L), Map.entry("B", 333L), Map.entry("A", 333L));
    }

    @Test
    void weightedAndExactSplits() {
        assertThat(Splits.parse("Aino*2;Ben", 9000)).containsExactly(Map.entry("Aino", 6000L), Map.entry("Ben", 3000L));
        assertThat(Splits.parse("Aino=5.00; Chloe=20", 2500)).containsExactly(
                Map.entry("Aino", 500L), Map.entry("Chloe", 2000L));
    }

    @Test
    void weightedSplitsAlwaysSumExactlyAndStayWithinOneCent() {
        var rng = new Random(42);
        for (int run = 0; run < 500; run++) {
            long amount = rng.nextLong(10_000_000);
            var weights = new LinkedHashMap<String, Integer>();
            int people = 1 + rng.nextInt(9);
            for (int i = 0; i < people; i++) {
                weights.put("p" + i, 1 + rng.nextInt(5));
            }
            var shares = Splits.weighted(amount, weights);
            assertThat(shares.values().stream().mapToLong(Long::longValue).sum()).isEqualTo(amount);
            long total = weights.values().stream().mapToLong(Integer::longValue).sum();
            shares.forEach((name, share) ->
                    assertThat(Math.abs(share - (double) amount * weights.get(name) / total)).isLessThan(1.0));
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "A;A | listed twice",
            "A=4.00;B=5.00 | exact shares add up to 9.00, but the amount is 10.00",
            "A=5.00;B | can't mix",
            "A*0;B | positive whole number",
            "' ; ' | lists nobody",
            "=5 | name is empty"})
    void rejectsBadSplits(String spec, String fragment) {
        assertThatThrownBy(() -> Splits.parse(spec, 1000))
                .isInstanceOf(InvalidInputException.class)
                .hasMessageContaining(fragment);
    }
}
