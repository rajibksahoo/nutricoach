package com.nutricoach.health.entity;

import com.nutricoach.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.util.UUID;

/** What the client's phone recorded on one day. */
@Entity
@Table(name = "client_health_days")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ClientHealthDay extends BaseEntity {

    @Column(name = "coach_id", nullable = false)
    private UUID coachId;

    @Column(name = "client_id", nullable = false)
    private UUID clientId;

    @Column(nullable = false)
    private LocalDate day;

    private Integer steps;

    /** Of the night that ended on this day. */
    @Column(name = "sleep_minutes")
    private Integer sleepMinutes;
}
