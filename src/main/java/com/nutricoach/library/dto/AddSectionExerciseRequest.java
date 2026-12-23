package com.nutricoach.library.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.UUID;

public record AddSectionExerciseRequest(
        @NotNull UUID exerciseId,
        Integer position,
        Integer sets,
        Integer reps,
        Integer durationSeconds,
        Integer restSeconds,
        @Size(max = 40) String weight,
        @Size(max = 20) String tempo,
        @DecimalMin("1") @DecimalMax("10") BigDecimal rpe,
        String notes) {}
