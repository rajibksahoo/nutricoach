package com.nutricoach.plans.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.util.List;

/** Creates or replaces a coach's own meal. */
public record SaveLibraryMealRequest(
        @NotBlank(message = "Meal name is required")
        @Size(max = 200, message = "Name must be 200 characters or fewer")
        String name,

        /** What one serving is called, e.g. "bowl". Defaults to "serving". */
        @Size(max = 30, message = "Serving must be 30 characters or fewer")
        String servingUnit,

        /** How to make it, one step per line. */
        @Size(max = 4000, message = "Recipe must be 4,000 characters or fewer")
        String recipe,

        @NotEmpty(message = "Add at least one ingredient")
        @Size(max = 30, message = "A meal has at most 30 ingredients")
        List<@NotNull @Valid MealIngredientRequest> ingredients
) {}
