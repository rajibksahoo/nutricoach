package com.nutricoach.progress.entity;

import com.nutricoach.common.entity.BaseEntity;
import com.nutricoach.forms.entity.FormAnswer;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "check_ins")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CheckIn extends BaseEntity {

    @Column(name = "coach_id", nullable = false)
    private UUID coachId;

    @Column(name = "client_id", nullable = false)
    private UUID clientId;

    /** Null for a client who only trains. */
    @Column(name = "meal_plan_id")
    private UUID mealPlanId;

    @Column(name = "check_in_date", nullable = false)
    private LocalDate checkInDate;

    @Column(name = "adherence_percent")
    private Integer adherencePercent;

    @Column(name = "client_notes", columnDefinition = "text")
    private String clientNotes;

    @Column(name = "deleted_at")
    private java.time.Instant deletedAt;

    @Column(name = "coach_notes", columnDefinition = "text")
    private String coachNotes;

    /** Answers to the coach's own check-in questions. Null when there were none. */
    @JdbcTypeCode(SqlTypes.JSON)
    private List<FormAnswer> answers;

    /** False when the coach typed it in. */
    @Column(name = "sent_by_client", nullable = false)
    private boolean sentByClient;

    /** When the coach replied or marked it as done. Only means something for one sent by the client. */
    @Column(name = "reviewed_at")
    private java.time.Instant reviewedAt;
}
