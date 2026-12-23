package com.nutricoach.plans.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateLibraryMealPlanRequest(
        @NotBlank(message = "Plan name is required")
        @Size(max = 150, message = "Name must be 150 characters or fewer")
        String name
) {}
