package io.github.srvnt.settleup.trip;

import io.github.srvnt.settleup.engine.Expense;
import io.github.srvnt.settleup.engine.Money;
import io.github.srvnt.settleup.trip.TripDtos.ExpenseBody;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "expense")
public class TripExpense {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "trip_id")
    private Trip trip;

    @Column(nullable = false)
    private int position;

    @Column(nullable = false)
    private String description;

    @Column(name = "paid_by", nullable = false)
    private String paidBy;

    @Column(name = "amount_cents", nullable = false)
    private long amountCents;

    @Column(name = "split_between", nullable = false)
    private String splitBetween;

    protected TripExpense() {
    }

    public TripExpense(Expense expense, String splitBetween) {
        this.id = UUID.randomUUID();
        this.description = expense.description();
        this.paidBy = expense.paidBy();
        this.amountCents = expense.amountCents();
        this.splitBetween = splitBetween;
    }

    void attach(Trip trip, int position) {
        this.trip = trip;
        this.position = position;
    }

    public ExpenseBody toBody() {
        return new ExpenseBody(description, paidBy, Money.format(amountCents), splitBetween);
    }

    public long getAmountCents() {
        return amountCents;
    }
}
