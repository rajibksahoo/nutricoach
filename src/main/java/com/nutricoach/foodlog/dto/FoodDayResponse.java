package com.nutricoach.foodlog.dto;

import com.nutricoach.plans.entity.Meal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

/** One day of eating next to what was planned. */
public record FoodDayResponse(
        LocalDate date,
        /** Null when no plan covers this day, and then {@code target} and {@code meals} are empty too. */
        UUID planId,
        String planName,
        Macros target,
        Macros eaten,
        List<PlannedMeal> meals,
        /** Everything that was not on the plan. */
        List<FoodLogEntryResponse> extras,
        /** Null for the coach. */
        PhotoAccess photos
) {
    public record PlannedMeal(Meal.MealType mealType, String name, LocalTime timeOfDay, List<PlannedFood> items) {}

    public record PlannedFood(
            UUID mealItemId,
            String name,
            BigDecimal quantityGrams,
            BigDecimal servingQuantity,
            String servingUnit,
            Integer calories,
            BigDecimal proteinG,
            BigDecimal carbsG,
            BigDecimal fatG,
            /** What was eaten for it: the same, or a swap. Null when not ticked off. */
            FoodLogEntryResponse eaten) {}

    public record PhotoAccess(
            /** Whether the client agreed to photos being sent to our AI provider. */
            boolean agreed,
            /** How many more photos can be read today. */
            int left) {}
}
