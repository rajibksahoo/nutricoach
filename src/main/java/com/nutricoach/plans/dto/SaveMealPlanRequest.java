package com.nutricoach.plans.dto;

import com.nutricoach.plans.entity.Meal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

/**
 * The whole plan as the planner shows it; saving replaces everything in the plan.
 *
 * <p>A day entry may cover several weekdays, so "the same food every day" is sent
 * once with {@code dayNumbers} 1 to 7.
 */
public record SaveMealPlanRequest(

        @NotBlank(message = "Plan name is required")
        @Size(max = 150, message = "Name must be 150 characters or fewer")
        String name,

        @Size(max = 2000, message = "Notes must be 2000 characters or fewer")
        String description,

        @Min(value = 500, message = "Calorie target must be at least 500")
        @Max(value = 10000, message = "Calorie target must be 10,000 or less")
        Integer totalCaloriesTarget,

        @NotNull(message = "Days are required")
        @Size(max = 7, message = "A plan has at most 7 days")
        List<@NotNull @Valid Day> days
) {
    public record Day(
            @NotEmpty(message = "Each day entry needs at least one weekday")
            List<@NotNull @Min(value = 1, message = "Day number must be between 1 and 7")
                 @Max(value = 7, message = "Day number must be between 1 and 7") Integer> dayNumbers,

            @NotNull(message = "Meals are required")
            @Size(max = 12, message = "A day has at most 12 meals")
            List<@NotNull @Valid MealEntry> meals
    ) {}

    public record MealEntry(
            @NotNull(message = "Meal type is required")
            Meal.MealType mealType,

            @NotBlank(message = "Meal name is required")
            @Size(max = 150, message = "Meal name must be 150 characters or fewer")
            String name,

            LocalTime timeOfDay,

            @NotNull(message = "Items are required")
            @Size(max = 40, message = "A meal has at most 40 foods")
            List<@NotNull @Valid Item> items
    ) {}

    /**
     * Names a food with {@code foodItemId}, or carries its own {@code customName} and
     * macros. Macros sent alongside a {@code foodItemId} are ignored: they are worked
     * out from the food.
     *
     * <p>When the food is a meal, {@code servingQuantity} says how many servings and
     * {@code ingredients} what one serving holds. Leave {@code ingredients} out to use
     * the library's version. The same goes for {@code recipe}; send it empty for no recipe.
     */
    public record Item(
            UUID foodItemId,

            @Size(max = 200, message = "Food name must be 200 characters or fewer")
            String customName,

            @NotNull(message = "Quantity is required")
            @DecimalMin(value = "0.5", message = "Quantity must be at least 0.5 g")
            @DecimalMax(value = "5000", message = "Quantity must be 5,000 g or less")
            BigDecimal quantityGrams,

            @Positive(message = "Serving quantity must be more than zero")
            @DecimalMax(value = "999", message = "Serving quantity must be 999 or less")
            BigDecimal servingQuantity,

            @Size(max = 30, message = "Serving unit must be 30 characters or fewer")
            String servingUnit,

            @PositiveOrZero @Max(value = 50000, message = "Calories are too high") Integer calories,
            @PositiveOrZero @DecimalMax(value = "5000", message = "Protein is too high") BigDecimal proteinG,
            @PositiveOrZero @DecimalMax(value = "5000", message = "Carbs are too high") BigDecimal carbsG,
            @PositiveOrZero @DecimalMax(value = "5000", message = "Fat is too high") BigDecimal fatG,

            @Size(min = 1, max = 30, message = "A meal has 1 to 30 ingredients")
            List<@NotNull @Valid MealIngredientRequest> ingredients,

            @Size(max = 4000, message = "Recipe must be 4000 characters or fewer")
            String recipe
    ) {}
}
