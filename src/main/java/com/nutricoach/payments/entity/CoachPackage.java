package com.nutricoach.payments.entity;

import com.nutricoach.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/** Something a coach sells, such as "3 months of coaching". Only used to fill in a new payment. */
@Entity
@Table(name = "coach_packages")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CoachPackage extends BaseEntity {

    @Column(name = "coach_id", nullable = false)
    private UUID coachId;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(name = "amount_paise", nullable = false)
    private long amountPaise;

    /** Null when it is paid once. */
    @Column(name = "repeat_months")
    private Integer repeatMonths;

    @Column(name = "deleted_at")
    private Instant deletedAt;
}
