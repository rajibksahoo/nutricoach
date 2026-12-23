package com.nutricoach.plans.entity;

import com.nutricoach.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.util.UUID;

/** One ingredient of a library meal, for one serving. {@code mealId} is a {@link FoodItem} with {@code meal} set. */
@Entity
@Table(name = "food_item_ingredients")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MealIngredientRow extends BaseEntity {

    @Column(name = "meal_id", nullable = false)
    private UUID mealId;

    @Column(name = "food_item_id", nullable = false)
    private UUID foodItemId;

    @Column(name = "quantity_grams", nullable = false, precision = 7, scale = 2)
    private BigDecimal quantityGrams;

    /** The amount as the coach wrote it, e.g. 1 + "glass". Both null when written in grams. */
    @Column(name = "serving_quantity", precision = 6, scale = 2)
    private BigDecimal servingQuantity;

    @Column(name = "serving_unit", length = 30)
    private String servingUnit;

    @Builder.Default
    @Column(name = "sequence_order", nullable = false)
    private int sequenceOrder = 0;
}
