package com.nutricoach.library.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Client finishes one of their workouts.
 * The (workoutId, date) pair must correspond to an actually-scheduled workout.
 *
 * @param sets what they did. Null marks the workout done and leaves any saved sets alone;
 *             sending it again replaces them, which is how a log is corrected.
 */
public record CompleteWorkoutRequest(
        @NotNull UUID workoutId,
        @NotNull LocalDate date,
        @Valid @Size(max = 500) List<@NotNull LogSetRequest> sets) {}
