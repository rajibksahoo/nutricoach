package com.nutricoach.plans.service;

import com.nutricoach.common.exception.NutriCoachException;
import com.nutricoach.plans.dto.MealIngredient;
import com.nutricoach.plans.dto.MealIngredientRequest;
import com.nutricoach.plans.entity.FoodItem;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/** The ingredients of one serving of a meal, with their foods, and what they add up to. */
record MealIngredients(List<Line> lines) {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    record Line(FoodItem food, BigDecimal grams, BigDecimal servingQuantity, String servingUnit) {}

    /** @param foods every food this coach may use, by id; a missing one is an error */
    static MealIngredients of(List<MealIngredientRequest> ingredients, Map<UUID, FoodItem> foods) {
        return new MealIngredients(ingredients.stream().map(i -> {
            FoodItem food = foods.get(i.foodItemId());
            if (food == null) throw NutriCoachException.notFound("Food item not found");
            if (food.isMeal()) throw NutriCoachException.badRequest("A meal cannot contain another meal");
            boolean hasServing = i.servingQuantity() != null && StringUtils.hasText(i.servingUnit());
            return new Line(food, i.quantityGrams(), hasServing ? i.servingQuantity() : null,
                    hasServing ? i.servingUnit().trim() : null);
        }).toList());
    }

    BigDecimal grams() {
        return lines.stream().map(Line::grams).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** Total of one macro in one serving, unrounded. */
    BigDecimal total(Function<FoodItem, BigDecimal> per100g) {
        return lines.stream().map(l -> per100g.apply(l.food()).multiply(l.grams())).reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(HUNDRED, 6, RoundingMode.HALF_UP);
    }

    /** One macro per 100 g of the finished meal. */
    BigDecimal per100g(Function<FoodItem, BigDecimal> per100g) {
        return total(per100g).multiply(HUNDRED).divide(grams(), 2, RoundingMode.HALF_UP);
    }

    /** As strict as the least strict ingredient, and unknown if any of them is. */
    FoodItem.Diet diet() {
        List<FoodItem.Diet> diets = lines.stream().map(l -> l.food().getDiet()).toList();
        return diets.contains(null) ? null : Collections.max(diets);
    }

    List<MealIngredient> toDto() {
        return lines.stream().map(l -> {
            BigDecimal factor = l.grams().divide(HUNDRED, 6, RoundingMode.HALF_UP);
            return new MealIngredient(l.food().getId(), l.food().getName(), l.grams(), l.servingQuantity(), l.servingUnit(),
                    l.food().getCaloriesPer100g().multiply(factor).setScale(0, RoundingMode.HALF_UP).intValue(),
                    scale(l.food().getProteinPer100g(), factor), scale(l.food().getCarbsPer100g(), factor),
                    scale(l.food().getFatPer100g(), factor));
        }).toList();
    }

    private static BigDecimal scale(BigDecimal per100g, BigDecimal factor) {
        return per100g.multiply(factor).setScale(2, RoundingMode.HALF_UP);
    }
}
