package com.nutricoach.foodlog.service;

import com.nutricoach.client.entity.Client;
import com.nutricoach.foodlog.dto.Macros;
import com.nutricoach.foodlog.dto.SwapOptionsResponse.Option;
import com.nutricoach.plans.entity.FoodItem;
import com.nutricoach.plans.entity.FoodItem.Diet;
import com.nutricoach.plans.entity.MealItem;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/** What a client can eat instead of a planned food: the same kind, about the same calories, and within their diet. */
final class FoodSwaps {

    private static final int MAX = 12;
    /** Beyond this the plate would look nothing like the plan, however well the calories match. */
    private static final BigDecimal MOST_TIMES = BigDecimal.valueOf(4);
    /** How far rounding to a portion may move the calories. */
    private static final double CALORIES_OFF = 0.2;

    private FoodSwaps() {}

    static List<Option> find(MealItem planned, FoodItem food, Collection<FoodItem> foods, Client.DietaryPref pref) {
        if (planned.getCalories() == null || planned.getCalories() == 0 || planned.getQuantityGrams().signum() == 0
                || food.getCategory() == FoodItem.Category.SPICE) return List.of();
        record Scored(Option option, double distance) {}
        return foods.stream()
                .filter(f -> !f.getId().equals(food.getId()) && f.isMeal() == food.isMeal() && f.getCategory() == food.getCategory())
                .filter(f -> f.getCaloriesPer100g().signum() > 0 && allowed(f, food, pref))
                .filter(f -> !uncooked(f) || uncooked(food))
                .map(f -> {
                    BigDecimal grams = BigDecimal.valueOf(planned.getCalories() * 100L)
                            .divide(f.getCaloriesPer100g(), 2, RoundingMode.HALF_UP);
                    FoodAmounts.Portion p = FoodAmounts.portion(f, grams);
                    Macros m = FoodAmounts.of(f, p.grams());
                    return new Scored(new Option(f.getId(), f.getName(), p.grams(), p.servings(), p.unit(),
                            m.calories(), m.proteinG(), m.carbsG(), m.fatG()), distance(planned, m));
                })
                .filter(s -> Math.abs(s.option().calories() - planned.getCalories()) <= planned.getCalories() * CALORIES_OFF)
                .filter(s -> s.option().quantityGrams().compareTo(planned.getQuantityGrams().multiply(MOST_TIMES)) <= 0
                        && s.option().quantityGrams().multiply(MOST_TIMES).compareTo(planned.getQuantityGrams()) >= 0)
                .sorted(Comparator.comparingDouble(Scored::distance).thenComparing(s -> s.option().name()))
                .limit(MAX).map(Scored::option).toList();
    }

    /** With no recorded diet, never less strict than what the coach planned. */
    static boolean allowed(FoodItem f, FoodItem planned, Client.DietaryPref pref) {
        if (pref == Client.DietaryPref.NON_VEG) return true;
        if (pref == Client.DietaryPref.JAIN) return f.isJain();
        Diet most = pref == null ? planned.getDiet() == null ? Diet.VEG : planned.getDiet() : switch (pref) {
            case VEGAN -> Diet.VEGAN;
            case EGGETARIAN -> Diet.EGG;
            default -> Diet.VEG;
        };
        return f.getDiet() != null && f.getDiet().compareTo(most) <= 0;
    }

    /**
     * "Rajma (dry)" is an ingredient. An egg is stored raw but counted in eggs, so it stays. Our own grains have a
     * serving when they are ready to eat; the others are flour, or millet to cook.
     */
    private static boolean uncooked(FoodItem f) {
        if (f.getServingUnit() == null && (f.getName().contains("(raw") || f.getName().contains("(dry"))) return true;
        return f.getCoachId() == null && f.getCategory() == FoodItem.Category.GRAIN
                && (f.getServingUnit() == null || f.getServingUnit().equals("tbsp"));
    }

    /** In calories, how differently they are spread over protein, carbs and fat. */
    private static double distance(MealItem planned, Macros m) {
        return 4 * apart(planned.getProteinG(), m.proteinG()) + 4 * apart(planned.getCarbsG(), m.carbsG())
                + 9 * apart(planned.getFatG(), m.fatG());
    }

    private static double apart(BigDecimal a, BigDecimal b) {
        return Math.abs((a == null ? 0 : a.doubleValue()) - b.doubleValue());
    }
}
