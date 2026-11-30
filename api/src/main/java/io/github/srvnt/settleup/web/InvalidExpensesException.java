package io.github.srvnt.settleup.web;

import io.github.srvnt.settleup.engine.Expense;
import io.github.srvnt.settleup.engine.ExpenseParser;
import io.github.srvnt.settleup.engine.ExpenseParser.RowError;
import java.util.List;

public class InvalidExpensesException extends RuntimeException {

    private final List<RowError> errors;

    public InvalidExpensesException(List<RowError> errors) {
        super(errors.size() == 1 ? "1 expense has a problem" : errors.size() + " expenses have problems");
        this.errors = List.copyOf(errors);
    }

    public static List<Expense> requireValid(ExpenseParser.Result result) {
        if (!result.ok()) {
            throw new InvalidExpensesException(result.errors());
        }
        return result.expenses();
    }

    public List<RowError> errors() {
        return errors;
    }
}
