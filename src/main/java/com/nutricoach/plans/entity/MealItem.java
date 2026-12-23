package com.nutricoach.plans.entity;

import com.nutricoach.plans.dto.MealIngredient;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import com.nutricoach.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "meal_items")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MealItem extends BaseEntity {

    @Column(name = "meal_id", nullable = false)
    private UUID mealId;

    /** Null when the item names a food outside the curated food_items set. */
    @Column(name = "food_item_id")
    private UUID foodItemId;

    /** Set only when {@link #foodItemId} is null; the macros here are the item's own. */
    @Column(name = "custom_name", length = 200)
    private String customName;

    @Column(name = "quantity_grams", nullable = false, precision = 7, scale = 2)
    private BigDecimal quantityGrams;

    @Builder.Default
    @Column(name = "quantity_unit", nullable = false, length = 20)
    private String quantityUnit = "g";

    /** The portion as the coach wrote it, e.g. 2 + "roti". Both null when written in grams. */
    @Column(name = "serving_quantity", precision = 6, scale = 2)
    private BigDecimal servingQuantity;

    @Column(name = "serving_unit", length = 30)
    private String servingUnit;

    /** Set when the food is a meal: one serving of it as this plan uses it, which may differ from the library. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column
    private List<MealIngredient> ingredients;

    /** The steps that go with {@link #ingredients}, one per line. Null for a plain food or when there are none. */
    @Column
    private String recipe;

    @Builder.Default
    @Column(name = "sequence_order", nullable = false)
    private int sequenceOrder = 0;

    @Column
    private Integer calories;

    @Column(name = "protein_g", precision = 6, scale = 2)
    private BigDecimal proteinG;

    @Column(name = "carbs_g", precision = 6, scale = 2)
    private BigDecimal carbsG;

    @Column(name = "fat_g", precision = 6, scale = 2)
    private BigDecimal fatG;
}
