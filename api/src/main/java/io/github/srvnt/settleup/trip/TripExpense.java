package io.github.srvnt.settleup.trip;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.UUID;

/** An expense as the user entered it. The split is kept as written so it round-trips to the editor. */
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

    public TripExpense(String description, String paidBy, long amountCents, String splitBetween) {
        this.id = UUID.randomUUID();
        this.description = description;
        this.paidBy = paidBy;
        this.amountCents = amountCents;
        this.splitBetween = splitBetween;
    }

    void attach(Trip trip, int position) {
        this.trip = trip;
        this.position = position;
    }

    public String getDescription() {
        return description;
    }

    public String getPaidBy() {
        return paidBy;
    }

    public long getAmountCents() {
        return amountCents;
    }

    public String getSplitBetween() {
        return splitBetween;
    }
}
