package com.nutricoach.library.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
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
 * @param rating how it felt, 1 to 5. Null leaves an earlier rating alone, so it can also be sent on its own afterwards.
 * @param note a word to the coach. Null leaves it alone and empty text clears it.
 */
public record CompleteWorkoutRequest(
        @NotNull UUID workoutId,
        @NotNull LocalDate date,
        @Valid @Size(max = 500) List<@NotNull LogSetRequest> sets,
        @Min(value = 1, message = "Rate it from 1 to 5") @Max(value = 5, message = "Rate it from 1 to 5") Integer rating,
        @Size(max = 500, message = "Keep the note to 500 characters") String note) {}
