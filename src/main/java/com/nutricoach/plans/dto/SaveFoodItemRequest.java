package com.nutricoach.plans.dto;

import com.nutricoach.plans.entity.FoodItem;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;

/** Creates or replaces a coach's own food. Macros are per 100 g; the portion is optional. */
public record SaveFoodItemRequest(
        @NotBlank(message = "Food name is required")
        @Size(max = 200, message = "Name must be 200 characters or fewer")
        String name,

        /** Defaults to OTHER. */
        FoodItem.Category category,

        @NotNull(message = "Calories are required")
        @PositiveOrZero(message = "Calories cannot be negative")
        @DecimalMax(value = "950", message = "No food has more than 950 kcal per 100 g. Check the weight and calories.")
        BigDecimal caloriesPer100g,

        @NotNull(message = "Protein is required")
        @PositiveOrZero(message = "Protein cannot be negative")
        @DecimalMax(value = "100", message = "Protein cannot weigh more than the food itself")
        BigDecimal proteinPer100g,

        @NotNull(message = "Carbs are required")
        @PositiveOrZero(message = "Carbs cannot be negative")
        @DecimalMax(value = "100", message = "Carbs cannot weigh more than the food itself")
        BigDecimal carbsPer100g,

        @NotNull(message = "Fat is required")
        @PositiveOrZero(message = "Fat cannot be negative")
        @DecimalMax(value = "100", message = "Fat cannot weigh more than the food itself")
        BigDecimal fatPer100g,

        @Size(max = 30, message = "Serving must be 30 characters or fewer")
        String servingUnit,

        @DecimalMin(value = "0.5", message = "Serving weight must be at least 0.5 g")
        @DecimalMax(value = "5000", message = "Serving weight must be 5,000 g or less")
        BigDecimal servingGrams,

        /** Optional. Without it the food is not suggested to clients who follow a diet. */
        FoodItem.Diet diet,

        Boolean jain
) {
    @AssertTrue(message = "A food with egg, meat or fish cannot be Jain")
    public boolean isDietPossible() {
        return !Boolean.TRUE.equals(jain) || diet == FoodItem.Diet.VEGAN || diet == FoodItem.Diet.VEG;
    }

    @AssertTrue(message = "A serving needs both a name and a weight in grams")
    public boolean isServingComplete() {
        return (servingUnit == null || servingUnit.isBlank()) == (servingGrams == null);
    }
}
