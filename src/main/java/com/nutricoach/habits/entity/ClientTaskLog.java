package com.nutricoach.habits.entity;

import com.nutricoach.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** What a client recorded for one habit or task on one day. */
@Entity
@Table(name = "client_task_logs")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ClientTaskLog extends BaseEntity {

    @Column(name = "coach_id", nullable = false)
    private UUID coachId;

    @Column(name = "client_id", nullable = false)
    private UUID clientId;

    @Column(name = "task_id", nullable = false)
    private UUID taskId;

    @Column(name = "log_date", nullable = false)
    private LocalDate logDate;

    @Column(precision = 9, scale = 2)
    private BigDecimal value;

    @Column(nullable = false)
    private boolean done;
}
