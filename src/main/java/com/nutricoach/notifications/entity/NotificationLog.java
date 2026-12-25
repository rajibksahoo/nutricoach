package com.nutricoach.notifications.entity;

import jakarta.persistence.*;
import lombok.*;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "notification_logs")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EntityListeners(AuditingEntityListener.class)
public class NotificationLog {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(updatable = false, nullable = false)
    private UUID id;

    @Column(name = "coach_id", nullable = false)
    private UUID coachId;

    @Column(name = "client_id")   // nullable
    private UUID clientId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Channel channel;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Type type;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Status status = Status.PENDING;

    @Column(name = "external_id", length = 100)
    private String externalId;

    @Column(name = "message_body", columnDefinition = "text")
    private String messageBody;

    @Column(name = "sent_at")
    private Instant sentAt;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public enum Channel { SMS, WHATSAPP, PUSH }
    /** CLIENT_MESSAGE, PAYMENT_REPORTED and CHECK_IN_SENT go to the coach; their clientId is who it is about. */
    public enum Type { OTP, MEAL_PLAN_SHARE, CHECK_IN_REMINDER, PROGRESS_UPDATE, BILLING_ALERT, PORTAL_INVITE, NEW_MESSAGE, FORM_REQUEST, HABIT_REMINDER, CLIENT_MESSAGE, WORKOUT_REMINDER, PAYMENT_REMINDER, PAYMENT_REPORTED, CHECK_IN_SENT, CHECK_IN_REPLY }
    public enum Status { PENDING, SENT, FAILED }
}
