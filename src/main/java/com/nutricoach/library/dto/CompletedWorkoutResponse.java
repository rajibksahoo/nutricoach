package com.nutricoach.library.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record CompletedWorkoutResponse(
        UUID workoutId,
        String workoutName,
        LocalDate date,
        boolean completed,
        /** Exercises where this workout beat everything the client had logged before. */
        List<String> newPersonalBests) {}
