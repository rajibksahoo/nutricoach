package com.nutricoach.plans.dto;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * One ingredient of a meal, for one serving. Also the form a plan stores its own copy
 * of a meal in ({@code meal_items.ingredients}), so only ever add nullable fields.
 */
public record MealIngredient(
        UUID foodItemId,
        String name,
        BigDecimal quantityGrams,
        /** The amount as written, e.g. 1 + "glass". Null when written in grams. */
        BigDecimal servingQuantity,
        String servingUnit,
        Integer calories,
        BigDecimal proteinG,
        BigDecimal carbsG,
        BigDecimal fatG
) {}
