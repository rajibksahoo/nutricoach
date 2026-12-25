package com.nutricoach.library.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.util.UUID;

/** One set the client did. {@code exerciseId} is what they did, which is not the planned exercise after a swap. */
public record LogSetRequest(
        @NotNull UUID sectionExerciseId,
        @NotNull UUID exerciseId,
        @Min(1) @Max(50) int setNumber,
        @Min(0) @Max(9999) Integer reps,
        @DecimalMin("0") @DecimalMax("999.99") BigDecimal weightKg,
        @Min(0) @Max(86400) Integer durationSeconds,
        @DecimalMin("1") @DecimalMax("10") BigDecimal rpe) {}
