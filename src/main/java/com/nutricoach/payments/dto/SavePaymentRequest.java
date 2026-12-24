package com.nutricoach.payments.dto;

import jakarta.validation.constraints.*;

import java.time.LocalDate;

public record SavePaymentRequest(
        @NotBlank(message = "Name is required")
        @Size(max = 100, message = "Name must be under 100 characters")
        String name,

        @NotNull(message = "Amount is required")
        @Min(value = 100, message = "The amount must be at least ₹1")
        @Max(value = 100_000_000, message = "The amount must be at most ₹10,00,000")
        Long amountPaise,

        @NotNull(message = "Due date is required")
        LocalDate dueOn,

        /** Left out when it is paid once. */
        @Min(value = 1, message = "It can repeat every 1 to 12 months")
        @Max(value = 12, message = "It can repeat every 1 to 12 months")
        Integer repeatMonths,

        boolean remind
) {}
