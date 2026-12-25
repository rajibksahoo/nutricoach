package com.nutricoach.library.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** One finished workout as the coach reviews it: what was planned beside what was done. */
public record WorkoutLogResponse(
        UUID id,
        UUID workoutId,
        String workoutName,
        LocalDate date,
        Instant completedAt,
        /** How it felt to the client, 1 to 5. */
        Integer rating,
        String clientNote,
        /** Empty when the client only marked the workout done. */
        List<LoggedExercise> exercises) {

    public record LoggedExercise(
            UUID exerciseId,
            String name,
            /** Both null when the coach has removed the exercise since. */
            Integer plannedSets,
            String target,
            List<LoggedSetResponse> sets,
            /** Name of the planned exercise, when the client swapped it for this one. */
            String insteadOf) {}
}
