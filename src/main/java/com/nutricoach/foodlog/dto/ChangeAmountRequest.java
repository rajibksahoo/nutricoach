package com.nutricoach.foodlog.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

/** How much of a logged food was eaten, compared with what is logged now: 0.5 for half. */
public record ChangeAmountRequest(
        @NotNull(message = "Enter an amount")
        @DecimalMin(value = "0.05", message = "That amount is too small")
        @DecimalMax(value = "20", message = "That amount is too large")
        BigDecimal times) {}
