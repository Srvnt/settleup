package io.github.srvnt.settleup.engine;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.srvnt.settleup.engine.ExpenseParser.RawExpense;
import io.github.srvnt.settleup.engine.ExpenseParser.RowError;
import java.util.List;
import org.junit.jupiter.api.Test;

class ExpenseParserTest {

    @Test
    void reportsEveryBadRowWithItsIndex() {
        var result = ExpenseParser.parse(List.of(
                new RawExpense("Dinner", "A", "30", "A;B;C"),
                new RawExpense("Taxi", "B", "1.234", "A;B"),
                new RawExpense("", "B", "5", "A;B"),
                new RawExpense("Lunch", "a", "10", "A;B")));
        assertThat(result.expenses()).hasSize(1);
        assertThat(result.errors()).containsExactly(
                new RowError(1, "amount '1.234' has more than 2 decimal places"),
                new RowError(2, "Description is empty"),
                new RowError(3, "'a' looks like a typo of 'A' (names are case-sensitive)"));
    }

    @Test
    void balancesAndNaiveCount() {
        var expenses = ExpenseParser.parse(List.of(
                new RawExpense("Internet", "Aino", "150", "Aino;Ben;Chloe;Dev;Emil"),
                new RawExpense("Cleaning", "Dev", "150", "Aino;Ben;Chloe;Dev;Emil"),
                new RawExpense("Concert", "Aino", "30", "Ben"),
                new RawExpense("Pizza", "Emil", "40", "Chloe;Emil"))).expenses();
        assertThat(Ledger.balances(expenses)).containsExactly(
                java.util.Map.entry("Aino", 12000L), java.util.Map.entry("Ben", -9000L),
                java.util.Map.entry("Chloe", -8000L), java.util.Map.entry("Dev", 9000L),
                java.util.Map.entry("Emil", -4000L));
        assertThat(Ledger.pairwiseDebtCount(expenses)).isEqualTo(7);
    }
}
