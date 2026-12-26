package com.nutricoach.foodlog.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.nutricoach.foodlog.entity.ClientFoodLog;
import com.nutricoach.plans.entity.Meal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record AddFoodRequest(
        @NotNull(message = "Pick a day") LocalDate date,
        @NotNull(message = "Pick a meal") Meal.MealType mealType,
        /** Set to eat this instead of a planned food. Takes exactly one item. */
        UUID insteadOf,
        @NotEmpty(message = "Add at least one food") @Size(max = 20, message = "Add at most 20 foods at a time")
        List<@NotNull @Valid Item> items
) {
    /** One of our foods, whose numbers we work out, or anything else with its own. */
    @Schema(name = "LoggedFoodItem") // the API spec merges types with the same simple name
    public record Item(
            UUID foodItemId,
            @Size(max = 200, message = "Name must be 200 characters or fewer") String name,
            @DecimalMin(value = "0.1", message = "Enter an amount") @DecimalMax(value = "5000", message = "That amount is too large")
            BigDecimal quantityGrams,
            @DecimalMin(value = "0.01", message = "Enter an amount") @DecimalMax(value = "999", message = "That amount is too large")
            BigDecimal servingQuantity,
            @Size(max = 30, message = "Serving must be 30 characters or fewer") String servingUnit,
            @Min(value = 0, message = "Calories cannot be negative") @Max(value = 9999, message = "That is too many calories") Integer calories,
            @DecimalMin("0") @DecimalMax("999") BigDecimal proteinG,
            @DecimalMin("0") @DecimalMax("999") BigDecimal carbsG,
            @DecimalMin("0") @DecimalMax("999") BigDecimal fatG,
            /** Where it came from: PHOTO or BARCODE. Leave out otherwise. */
            ClientFoodLog.Source source) {}
}
