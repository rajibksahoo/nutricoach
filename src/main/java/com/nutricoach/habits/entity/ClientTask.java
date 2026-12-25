package com.nutricoach.habits.entity;

import com.nutricoach.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A daily habit or a one-time task. */
@Entity
@Table(name = "client_tasks")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ClientTask extends BaseEntity {

    @Column(name = "coach_id", nullable = false)
    private UUID coachId;

    /** Null for a template in the coach's library. */
    @Column(name = "client_id")
    private UUID clientId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Kind kind;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(length = 500)
    private String details;

    /** What a day has to reach, such as 8000 steps. Null for a habit that is only ticked off. */
    @Column(name = "target_value", precision = 9, scale = 2)
    private BigDecimal targetValue;

    @Column(length = 20)
    private String unit;

    /** The phone fills this habit in. Only with a target: steps, or hours of sleep. */
    @Enumerated(EnumType.STRING)
    @Column(name = "auto_source", length = 10)
    private AutoSource autoSource;

    /** Tasks only. */
    @Column(name = "due_date")
    private LocalDate dueDate;

    /** Send an evening WhatsApp message on days this is still open. */
    @Column(nullable = false)
    private boolean remind;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    public enum Kind { HABIT, TASK }

    public enum AutoSource { STEPS, SLEEP }
}
