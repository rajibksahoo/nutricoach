package com.nutricoach.plans.service;

import com.nutricoach.plans.entity.FoodItem;

import java.util.*;

/**
 * Finds one of our foods by the name an AI gave it.
 *
 * <p>Our names carry qualifiers a model never writes: "Idli (steamed)", "Chapati / Roti (cooked)".
 * So each food is known by its full name, its name without the part in brackets, and each side of a "/".
 *
 * <p>Short names collide: "Poha" is both "Poha (cooked)" at 130 kcal and "Poha (dry, flattened rice)"
 * at 356 kcal. The first in name order wins, which is always the same one and here the cooked form.
 */
public record FoodNames(Map<String, FoodItem> byName) {

    public static FoodNames of(Collection<FoodItem> foods) {
        Map<String, FoodItem> index = new HashMap<>();
        foods.stream().sorted(Comparator.comparing(FoodItem::getName, String.CASE_INSENSITIVE_ORDER)).forEach(food -> {
            String full = key(food.getName());
            index.putIfAbsent(full, food);
            int bracket = full.indexOf('(');
            String base = bracket > 0 ? full.substring(0, bracket).trim() : full;
            index.putIfAbsent(base, food);
            for (String alias : base.split("/")) {
                if (!alias.isBlank()) index.putIfAbsent(alias.trim(), food);
            }
        });
        return new FoodNames(index);
    }

    /** Null when we do not have it. */
    public FoodItem find(String name) {
        return byName.get(key(name));
    }

    private static String key(String name) {
        return name.toLowerCase(Locale.ROOT).trim();
    }
}
