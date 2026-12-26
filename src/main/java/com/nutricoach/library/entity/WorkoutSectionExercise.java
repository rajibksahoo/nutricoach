package com.nutricoach.library.entity;

import com.nutricoach.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "workout_section_exercises")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class WorkoutSectionExercise extends BaseEntity {

    @Column(name = "section_id", nullable = false)
    private UUID sectionId;

    @Column(name = "exercise_id", nullable = false)
    private UUID exerciseId;

    @Builder.Default
    @Column(nullable = false)
    private int position = 0;

    private Integer sets;
    private Integer reps;

    @Column(name = "duration_seconds")
    private Integer durationSeconds;

    @Column(name = "rest_seconds")
    private Integer restSeconds;

    @Column(length = 40)
    private String weight;

    /** Share of each client's one-rep max, in place of a weight. Never together with {@link #increaseKg}. */
    @Column(name = "percent_of_max")
    private Integer percentOfMax;

    /** How much to add once every set hit its reps. {@link #weight} is then where the client starts. */
    @Column(name = "increase_kg")
    private BigDecimal increaseKg;

    /** Seconds down, pause, up, pause: "3-1-1-0". */
    @Column(length = 20)
    private String tempo;

    /** Target effort, 1 to 10. */
    private BigDecimal rpe;

    @Column(columnDefinition = "text")
    private String notes;
}
