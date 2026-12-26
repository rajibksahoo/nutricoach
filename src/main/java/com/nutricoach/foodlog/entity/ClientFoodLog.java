package com.nutricoach.foodlog.entity;

import com.nutricoach.common.entity.BaseEntity;
import com.nutricoach.plans.entity.Meal;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Something a client ate. The name and numbers are its own, so later changes to a food or plan leave it alone. */
@Entity
@Table(name = "client_food_logs")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ClientFoodLog extends BaseEntity {

    @Column(name = "coach_id", nullable = false)
    private UUID coachId;

    @Column(name = "client_id", nullable = false)
    private UUID clientId;

    @Column(name = "log_date", nullable = false)
    private LocalDate logDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "meal_type", nullable = false, length = 20)
    private Meal.MealType mealType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Source source;

    /** The planned food this ticks off or replaces. The item is gone once the coach saves the plan again. */
    @Column(name = "meal_item_id")
    private UUID mealItemId;

    /** What that food was called. */
    @Column(name = "planned_name", length = 200)
    private String plannedName;

    @Column(name = "food_item_id")
    private UUID foodItemId;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(name = "quantity_grams", precision = 7, scale = 2)
    private BigDecimal quantityGrams;

    @Column(name = "serving_quantity", precision = 6, scale = 2)
    private BigDecimal servingQuantity;

    @Column(name = "serving_unit", length = 30)
    private String servingUnit;

    private Integer calories;

    @Column(name = "protein_g", precision = 6, scale = 2)
    private BigDecimal proteinG;

    @Column(name = "carbs_g", precision = 6, scale = 2)
    private BigDecimal carbsG;

    @Column(name = "fat_g", precision = 6, scale = 2)
    private BigDecimal fatG;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    public enum Source { PLAN, SWAP, FOOD, PHOTO, BARCODE, CUSTOM }
}
