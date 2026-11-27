package io.github.srvnt.settleup.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class MoneyTest {

    @ParameterizedTest
    @CsvSource({"12.50, 1250", "0, 0", "7, 700", "' 3.1 ', 310", ".5, 50", "7., 700", "1000000.01, 100000001"})
    void parsesValidAmounts(String text, long cents) {
        assertThat(Money.parse(text)).isEqualTo(cents);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "abc | not a valid amount",
            "'' | not a valid amount",
            ". | not a valid amount",
            "1.005 | more than 2 decimal places",
            "-5 | negative",
            "'12,50' | comma",
            "123456789012.00 | too large"})
    void rejectsBadAmounts(String text, String fragment) {
        assertThatThrownBy(() -> Money.parse(text))
                .isInstanceOf(InvalidInputException.class)
                .hasMessageContaining(fragment);
    }

    @ParameterizedTest
    @CsvSource({"123450, 1234.50", "-5, -0.05", "0, 0.00"})
    void formats(long cents, String text) {
        assertThat(Money.format(cents)).isEqualTo(text);
    }
}
