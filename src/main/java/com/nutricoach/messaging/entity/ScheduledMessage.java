package com.nutricoach.messaging.entity;

import com.nutricoach.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/** A message that goes into the client's chat later. */
@Entity
@Table(name = "scheduled_messages")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ScheduledMessage extends BaseEntity {

    @Column(name = "coach_id", nullable = false)
    private UUID coachId;

    @Column(name = "client_id", nullable = false)
    private UUID clientId;

    /** May contain {@code {name}}, filled in when it is sent. */
    @Column(nullable = false, length = 2000)
    private String content;

    @Column(name = "send_at", nullable = false)
    private Instant sendAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Source source;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Status status = Status.WAITING;

    public enum Source { COACH, WELCOME }

    /** {@code NOT_SENT}: its time passed while it could not go out, so the coach should decide. */
    public enum Status { WAITING, SENT, CANCELLED, NOT_SENT }
}
