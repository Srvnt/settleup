package io.github.srvnt.settleup.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/** Validates raw rows as a whole, collecting every problem rather than stopping at the first. */
public final class ExpenseParser {

    public record RawExpense(String description, String paidBy, String amount, String splitBetween) {
    }

    public record RowError(int row, String message) {
    }

    public record Result(List<Expense> expenses, List<RowError> errors) {
        public boolean ok() {
            return errors.isEmpty();
        }
    }

    private ExpenseParser() {
    }

    /** {@code row} in errors is the zero-based index into {@code rows}. */
    public static Result parse(List<RawExpense> rows) {
        var expenses = new ArrayList<Expense>();
        var errors = new ArrayList<RowError>();
        var spellings = new HashMap<String, String>();
        for (int i = 0; i < rows.size(); i++) {
            try {
                Expense expense = parseRow(rows.get(i));
                for (String name : Stream.concat(Stream.of(expense.paidBy()), expense.shares().keySet().stream()).toList()) {
                    String known = spellings.putIfAbsent(name.toLowerCase(Locale.ROOT), name);
                    if (known != null && !known.equals(name)) {
                        throw new InvalidInputException(
                                "'%s' looks like a typo of '%s' (names are case-sensitive)".formatted(name, known));
                    }
                }
                expenses.add(expense);
            } catch (InvalidInputException e) {
                errors.add(new RowError(i, e.getMessage()));
            }
        }
        return new Result(List.copyOf(expenses), List.copyOf(errors));
    }

    private static Expense parseRow(RawExpense row) {
        String description = required(row.description(), "Description");
        String paidBy = required(row.paidBy(), "Paid by");
        long amount;
        try {
            amount = Money.parse(required(row.amount(), "Amount"));
        } catch (InvalidInputException e) {
            throw e.getMessage().endsWith("is empty") ? e : new InvalidInputException("amount " + e.getMessage());
        }
        var shares = Splits.parse(required(row.splitBetween(), "Split between"), amount);
        return new Expense(description, paidBy, amount, shares);
    }

    private static String required(String value, String label) {
        if (value == null || value.isBlank()) {
            throw new InvalidInputException(label + " is empty");
        }
        return value.strip();
    }
}
