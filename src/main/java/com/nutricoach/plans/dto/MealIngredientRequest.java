package com.nutricoach.plans.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.util.UUID;

/** An ingredient for one serving of a meal. Macros are always worked out from the food. */
public record MealIngredientRequest(
        @NotNull(message = "Every ingredient needs a food")
        UUID foodItemId,

        @NotNull(message = "Ingredient quantity is required")
        @DecimalMin(value = "0.5", message = "Ingredient quantity must be at least 0.5 g")
        @DecimalMax(value = "5000", message = "Ingredient quantity must be 5,000 g or less")
        BigDecimal quantityGrams,

        @Positive(message = "Serving quantity must be more than zero")
        @DecimalMax(value = "999", message = "Serving quantity must be 999 or less")
        BigDecimal servingQuantity,

        @Size(max = 30, message = "Serving unit must be 30 characters or fewer")
        String servingUnit
) {}
