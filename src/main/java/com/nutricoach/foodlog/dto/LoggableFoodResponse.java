package com.nutricoach.foodlog.dto;

import java.math.BigDecimal;
import java.util.UUID;

/** A food or a whole meal a client can log. */
public record LoggableFoodResponse(
        UUID id,
        String name,
        String nameHindi,
        boolean meal,
        /** Everyday portion, e.g. "roti" = 40 g. Null when the food is weighed. */
        String servingUnit,
        BigDecimal servingGrams,
        BigDecimal caloriesPer100g,
        BigDecimal proteinPer100g,
        BigDecimal carbsPer100g,
        BigDecimal fatPer100g) {}
