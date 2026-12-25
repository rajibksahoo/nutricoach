package com.nutricoach.foodlog.dto;

import com.nutricoach.foodlog.entity.ClientFoodLog;
import com.nutricoach.plans.entity.Meal;

import java.math.BigDecimal;
import java.util.UUID;

public record FoodLogEntryResponse(
        UUID id,
        Meal.MealType mealType,
        ClientFoodLog.Source source,
        /** What was planned instead, for a swap. */
        String plannedName,
        UUID foodItemId,
        String name,
        BigDecimal quantityGrams,
        BigDecimal servingQuantity,
        String servingUnit,
        Integer calories,
        BigDecimal proteinG,
        BigDecimal carbsG,
        BigDecimal fatG
) {}
