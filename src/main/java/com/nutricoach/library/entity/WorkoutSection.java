package com.nutricoach.library.entity;

import com.nutricoach.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "workout_sections")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class WorkoutSection extends BaseEntity {

    @Column(name = "coach_id", nullable = false)
    private UUID coachId;

    @Column(nullable = false, length = 150)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "section_type", nullable = false, length = 20)
    private Type sectionType;

    @Column(columnDefinition = "text")
    private String description;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Format format = Format.STRAIGHT;

    private Integer rounds;

    /** The clock of an AMRAP or EMOM block. */
    @Column(name = "duration_seconds")
    private Integer durationSeconds;

    /** Set when this block belongs to one client's own copy of a program, so the library leaves it out. */
    @Column(name = "client_id")
    private UUID clientId;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    /** How the exercises in the block are done. Everything but STRAIGHT is done back to back, in rounds. */
    public enum Format { STRAIGHT, SUPERSET, CIRCUIT, INTERVAL, AMRAP, EMOM }

    public enum Type { WARM_UP, MAIN, ACCESSORY, COOL_DOWN, FINISHER }
}
