package com.nutricoach.library.dto;

import com.nutricoach.library.entity.WorkoutSection;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * A whole program that is not saved yet: what AI made of the coach's text, and what the coach sends back corrected.
 *
 * @param notes what AI had to assume or leave out
 */
public record ProgramDraft(
        @NotBlank @Size(max = 150) String name,
        @Size(max = 2000) String description,
        @Min(1) @Max(MAX_WEEKS) int weeks,
        @Size(max = 60) String modality,
        @Size(max = 40) String experienceLevel,
        @NotEmpty @Size(max = MAX_WORKOUTS) List<@NotNull @Valid DraftWorkout> workouts,
        @NotEmpty @Size(max = MAX_WEEKS * 7) List<@NotNull @Valid DraftDay> days,
        List<String> notes
) {
    public static final int MAX_WEEKS = 12;
    public static final int MAX_WORKOUTS = 40;
    public static final int MAX_SECTIONS = 10;
    public static final int MAX_EXERCISES = 30;

    /** @param workout which of the workouts, counted from 0 */
    public record DraftDay(@Min(1) int dayNumber, @Min(0) int workout) {}

    public record DraftWorkout(
            @NotBlank @Size(max = 150) String name,
            @NotEmpty @Size(max = MAX_SECTIONS) List<@NotNull @Valid DraftSection> sections) {}

    public record DraftSection(
            @NotBlank @Size(max = 150) String name,
            @NotNull WorkoutSection.Type type,
            @NotNull WorkoutSection.Format format,
            @Min(1) @Max(50) Integer rounds,
            @Min(1) @Max(7200) Integer durationSeconds,
            @NotEmpty @Size(max = MAX_EXERCISES) List<@NotNull @Valid DraftExercise> exercises) {}

    /**
     * @param exerciseId  null when we have none by that name
     * @param name        ours, or what the plan called it when there is no match
     * @param addAsNew    the coach wants it added to their library under {@code name}
     * @param suggestions exercises with a similar name, only when there is no match
     */
    public record DraftExercise(
            UUID exerciseId,
            @NotBlank @Size(max = 150) String name,
            boolean addAsNew,
            @Min(1) @Max(50) Integer sets,
            @Min(1) @Max(1000) Integer reps,
            @Min(1) @Max(7200) Integer durationSeconds,
            @Min(1) @Max(3600) Integer restSeconds,
            @Size(max = 40) String weight,
            @Min(1) @Max(120) Integer percentOfMax,
            @DecimalMin("0.25") @DecimalMax("20") @Digits(integer = 2, fraction = 2) BigDecimal increaseKg,
            @Size(max = 20) String tempo,
            @DecimalMin("1") @DecimalMax("10") BigDecimal rpe,
            @Size(max = 500) String notes,
            List<DraftSuggestion> suggestions) {}

    public record DraftSuggestion(UUID exerciseId, String name) {}
}
