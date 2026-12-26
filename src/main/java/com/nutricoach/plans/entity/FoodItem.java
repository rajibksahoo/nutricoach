package com.nutricoach.plans.entity;

import com.nutricoach.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "food_items")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FoodItem extends BaseEntity {

    @Column(nullable = false, length = 200)
    private String name;

    @Column(name = "name_hindi", length = 200)
    private String nameHindi;

    @Column(name = "name_regional", length = 200)
    private String nameRegional;

    @Enumerated(EnumType.STRING)
    @Column(name = "cuisine_type", length = 30)
    private CuisineType cuisineType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Category category;

    @Column(name = "calories_per_100g", nullable = false, precision = 7, scale = 2)
    private BigDecimal caloriesPer100g;

    @Builder.Default
    @Column(name = "protein_per_100g", nullable = false, precision = 6, scale = 2)
    private BigDecimal proteinPer100g = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "carbs_per_100g", nullable = false, precision = 6, scale = 2)
    private BigDecimal carbsPer100g = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "fat_per_100g", nullable = false, precision = 6, scale = 2)
    private BigDecimal fatPer100g = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "fiber_per_100g", nullable = false, precision = 6, scale = 2)
    private BigDecimal fiberPer100g = BigDecimal.ZERO;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Source source = Source.IFCT;

    /** Null for a built-in food; otherwise only this coach may see or change it. */
    @Column(name = "coach_id")
    private UUID coachId;

    /** Everyday portion, e.g. "roti" = 40 g. Both null for foods that are normally weighed. */
    @Column(name = "serving_unit", length = 30)
    private String servingUnit;

    @Column(name = "serving_grams", precision = 7, scale = 2)
    private BigDecimal servingGrams;

    /** A whole dish made of other foods; see {@link MealIngredientRow}. Its macros come from them. */
    @Builder.Default
    @Column(name = "is_meal", nullable = false)
    private boolean meal = false;

    /** How to make a meal, one step per line. Null for plain foods. */
    @Column(columnDefinition = "text")
    private String recipe;

    /** Null when nobody said, and then only offered to clients who eat everything. */
    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private Diet diet;

    /** Whether Jains eat it: no root vegetables, for example. */
    @Builder.Default
    @Column(nullable = false)
    private boolean jain = false;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    public enum CuisineType {
        SOUTH_INDIAN, GUJARATI, PUNJABI, JAIN, BENGALI, RAJASTHANI, MAHARASHTRIAN, NORTH_EAST, PAN_INDIAN
    }

    public enum Category {
        GRAIN, PROTEIN, VEGETABLE, FRUIT, DAIRY, FAT, BEVERAGE, SPICE, OTHER
    }

    public enum Source { IFCT, USDA, CUSTOM }

    /** Strictest first, so a client can eat every food up to their own. */
    public enum Diet { VEGAN, VEG, EGG, NON_VEG }
}
