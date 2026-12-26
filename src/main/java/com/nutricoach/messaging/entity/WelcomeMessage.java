package com.nutricoach.messaging.entity;

import com.nutricoach.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.time.LocalTime;
import java.util.UUID;

/** One message of a coach's welcome series. */
@Entity
@Table(name = "welcome_messages")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class WelcomeMessage extends BaseEntity {

    @Column(name = "coach_id", nullable = false)
    private UUID coachId;

    /** Days after the client's first sign-in. 0 goes out right away. */
    @Column(nullable = false)
    private int day;

    @Column(name = "send_time", nullable = false)
    private LocalTime sendTime;

    @Column(nullable = false, length = 2000)
    private String content;

    @Column(name = "deleted_at")
    private Instant deletedAt;
}
