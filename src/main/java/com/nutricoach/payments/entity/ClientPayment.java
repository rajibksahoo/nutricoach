package com.nutricoach.payments.entity;

import com.nutricoach.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.UUID;

/**
 * One amount a client owes their coach, or has paid. The client pays the coach directly, so only the
 * coach can say it arrived.
 */
@Entity
@Table(name = "client_payments")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ClientPayment extends BaseEntity {

    @Column(name = "coach_id", nullable = false)
    private UUID coachId;

    @Column(name = "client_id", nullable = false)
    private UUID clientId;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(name = "amount_paise", nullable = false)
    private long amountPaise;

    @Column(name = "due_on", nullable = false)
    private LocalDate dueOn;

    /** Null when it is paid once. */
    @Column(name = "repeat_months")
    private Integer repeatMonths;

    /** The day of the month it renews on, kept apart from {@link #dueOn} because short months move that. */
    @Column(name = "renewal_day", nullable = false)
    private int renewalDay;

    @Column(nullable = false)
    private boolean remind;

    /** When the client said they paid. */
    @Column(name = "reported_at")
    private Instant reportedAt;

    /** Set by the coach. Null while it is open. */
    @Column(name = "paid_on")
    private LocalDate paidOn;

    /** The payment this one renews. */
    @Column(name = "previous_id")
    private UUID previousId;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    /** The next one, counted from the due date: paying late does not move the renewal. */
    public ClientPayment renewal() {
        YearMonth month = YearMonth.from(dueOn).plusMonths(repeatMonths);
        return ClientPayment.builder()
                .coachId(coachId).clientId(clientId).name(name).amountPaise(amountPaise)
                .dueOn(month.atDay(Math.min(renewalDay, month.lengthOfMonth())))
                .repeatMonths(repeatMonths).renewalDay(renewalDay).remind(remind).previousId(getId())
                .build();
    }
}
