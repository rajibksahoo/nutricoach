package com.nutricoach.forms.entity;

import com.nutricoach.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "forms")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Form extends BaseEntity {

    @Column(name = "coach_id", nullable = false)
    private UUID coachId;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(length = 1000)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Type type;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private List<FormQuestion> questions;

    /** QUESTIONNAIRE: sent to every new client. CHECK_IN: used by every client who has no form of their own. */
    @Column(nullable = false)
    private boolean automatic;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    /** A QUESTIONNAIRE is filled in once. The questions of a CHECK_IN form are part of every check-in. */
    public enum Type { QUESTIONNAIRE, CHECK_IN }
}
