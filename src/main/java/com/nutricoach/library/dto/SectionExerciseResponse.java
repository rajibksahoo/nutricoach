package com.nutricoach.library.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record SectionExerciseResponse(
        UUID id,
        UUID exerciseId,
        String exerciseName,
        int position,
        Integer sets,
        Integer reps,
        Integer durationSeconds,
        Integer restSeconds,
        String weight,
        String tempo,
        BigDecimal rpe,
        String notes) {}
