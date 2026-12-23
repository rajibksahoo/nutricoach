package com.nutricoach.plans.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** A meal in the library. All numbers are for one serving. */
public record LibraryMealResponse(
        UUID id,
        String name,
        /** False for a built-in meal, which the coach can use but not change. */
        boolean own,
        String servingUnit,
        BigDecimal servingGrams,
        Integer calories,
        BigDecimal proteinG,
        BigDecimal carbsG,
        BigDecimal fatG,
        String recipe,
        List<MealIngredient> ingredients
) {}
