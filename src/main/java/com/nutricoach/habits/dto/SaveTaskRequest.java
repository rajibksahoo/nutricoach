package com.nutricoach.habits.dto;

import com.nutricoach.habits.entity.ClientTask;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;

public record SaveTaskRequest(
        /** Fixed once it exists. */
        @NotNull(message = "Kind is required")
        ClientTask.Kind kind,

        @NotBlank(message = "Name is required")
        @Size(max = 100, message = "Name must be under 100 characters")
        String name,

        @Size(max = 500, message = "Details must be under 500 characters")
        String details,

        /** Habits only. Left out for a habit that is just ticked off. */
        @DecimalMin(value = "0", inclusive = false, message = "The target must be more than 0")
        @DecimalMax(value = "1000000", message = "The target must be at most 1000000")
        BigDecimal targetValue,

        @Size(max = 20, message = "The unit must be under 20 characters")
        String unit,

        /** Tasks only. */
        LocalDate dueDate,

        boolean remind,

        /** Habits with a target only: let the client's phone fill it in. The target is then steps, or hours of sleep. */
        ClientTask.AutoSource autoSource
) {}
