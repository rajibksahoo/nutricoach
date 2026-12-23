package com.nutricoach.library.entity;

import com.nutricoach.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** One set a client did, logged when they finish a workout. */
@Entity
@Table(name = "client_workout_sets")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ClientWorkoutSet extends BaseEntity {

    @Column(name = "coach_id", nullable = false)
    private UUID coachId;

    @Column(name = "client_id", nullable = false)
    private UUID clientId;

    @Column(name = "completion_id", nullable = false)
    private UUID completionId;

    @Column(name = "exercise_id", nullable = false)
    private UUID exerciseId;

    /** The line of the workout this belongs to. The coach may have removed it since. */
    @Column(name = "section_exercise_id", nullable = false)
    private UUID sectionExerciseId;

    @Column(name = "performed_on", nullable = false)
    private LocalDate performedOn;

    @Column(name = "set_number", nullable = false)
    private int setNumber;

    private Integer reps;

    @Column(name = "weight_kg")
    private BigDecimal weightKg;

    @Column(name = "duration_seconds")
    private Integer durationSeconds;

    /** How hard it felt, 1 to 10. */
    private BigDecimal rpe;
}
