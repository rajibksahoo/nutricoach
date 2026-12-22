package com.nutricoach.plans.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record MealItemResponse(
        UUID id,
        UUID foodItemId,
        String foodItemName,
        /** True when the item names its own food rather than a curated one. */
        boolean custom,
        BigDecimal quantityGrams,
        String quantityUnit,
        /** The portion as written, e.g. 2 + "roti". Null when written in grams. */
        BigDecimal servingQuantity,
        String servingUnit,
        Integer calories,
        BigDecimal proteinG,
        BigDecimal carbsG,
        BigDecimal fatG,
        /** One serving of a meal, as this plan uses it. Null for a plain food. */
        List<MealIngredient> ingredients,
        /** How to make a meal, one step per line. */
        String recipe
) {}
