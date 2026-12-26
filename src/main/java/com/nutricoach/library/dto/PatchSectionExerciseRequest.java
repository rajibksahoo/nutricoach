package com.nutricoach.library.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * A missing field is left as it is. Zero, or empty text, clears it.
 * A percent of max takes the place of a weight and an increase, and either of those of a percent.
 */
public record PatchSectionExerciseRequest(
        @PositiveOrZero Integer position,
        Integer sets,
        Integer reps,
        Integer durationSeconds,
        Integer restSeconds,
        @Size(max = 40) String weight,
        @Size(max = 20) String tempo,
        @DecimalMin("0") @DecimalMax("10") BigDecimal rpe,
        String notes,
        @Min(0) @Max(120) Integer percentOfMax,
        @DecimalMin("0") @DecimalMax("20") @Digits(integer = 2, fraction = 2) BigDecimal increaseKg) {}
