package com.nutricoach.foodlog.service;

import com.nutricoach.foodlog.dto.Macros;
import com.nutricoach.plans.entity.FoodItem;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Working out what an amount of a food holds. */
final class FoodAmounts {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal HALF = new BigDecimal("0.5");

    private FoodAmounts() {}

    /** An amount the way people measure this food: in halves of its serving, or to the nearest 5 g. */
    record Portion(BigDecimal grams, BigDecimal servings, String unit) {}

    static Portion portion(FoodItem food, BigDecimal grams) {
        if (food.getServingGrams() == null || food.getServingGrams().signum() == 0) {
            BigDecimal five = BigDecimal.valueOf(5);
            return new Portion(grams.divide(five, 0, RoundingMode.HALF_UP).max(BigDecimal.ONE).multiply(five), null, null);
        }
        BigDecimal servings = grams.divide(food.getServingGrams(), 4, RoundingMode.HALF_UP)
                .divide(HALF, 0, RoundingMode.HALF_UP).max(BigDecimal.ONE).multiply(HALF);
        return new Portion(servings.multiply(food.getServingGrams()), servings, food.getServingUnit());
    }

    static Macros of(FoodItem food, BigDecimal grams) {
        BigDecimal factor = grams.divide(HUNDRED, 6, RoundingMode.HALF_UP);
        return new Macros(food.getCaloriesPer100g().multiply(factor).setScale(0, RoundingMode.HALF_UP).intValue(),
                scale(food.getProteinPer100g(), factor), scale(food.getCarbsPer100g(), factor),
                scale(food.getFatPer100g(), factor));
    }

    static BigDecimal scale(BigDecimal value, BigDecimal factor) {
        return value == null ? null : value.multiply(factor).setScale(2, RoundingMode.HALF_UP);
    }
}
