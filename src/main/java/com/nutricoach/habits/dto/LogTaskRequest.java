package com.nutricoach.habits.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * What a client did on one day. Sending it again replaces it.
 *
 * @param value for a habit with a target; null clears the day
 * @param done  for a task, or a habit without a target
 */
public record LogTaskRequest(
        @NotNull(message = "Date is required")
        LocalDate date,

        @DecimalMin(value = "0", message = "The value can't be negative")
        @DecimalMax(value = "1000000", message = "The value must be at most 1000000")
        BigDecimal value,

        boolean done
) {}
