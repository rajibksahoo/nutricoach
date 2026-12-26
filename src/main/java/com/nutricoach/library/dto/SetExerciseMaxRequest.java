package com.nutricoach.library.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record SetExerciseMaxRequest(
        @NotNull(message = "Enter the weight")
        @DecimalMin(value = "1", message = "The weight must be at least 1 kg")
        @DecimalMax(value = "600", message = "The weight must be 600 kg or less")
        @Digits(integer = 3, fraction = 2, message = "Use at most 2 decimals")
        BigDecimal weightKg) {}
