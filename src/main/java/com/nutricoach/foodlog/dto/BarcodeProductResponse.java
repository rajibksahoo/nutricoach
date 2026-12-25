package com.nutricoach.foodlog.dto;

import java.math.BigDecimal;

/** A packaged product from Open Food Facts, which has to be credited where this is shown. */
public record BarcodeProductResponse(
        String barcode,
        String name,
        String brand,
        /** What the pack calls a serving. Null when unknown. */
        BigDecimal servingGrams,
        BigDecimal caloriesPer100g,
        BigDecimal proteinPer100g,
        BigDecimal carbsPer100g,
        BigDecimal fatPer100g) {}
