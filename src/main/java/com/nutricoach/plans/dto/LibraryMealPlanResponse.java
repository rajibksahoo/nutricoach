package com.nutricoach.plans.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record LibraryMealPlanResponse(
        UUID id,
        String name,
        String description,
        Integer totalCaloriesTarget,
        /** Average per day, over the days that have food. Null for an empty plan. */
        Integer avgCalories,
        BigDecimal avgProteinG,
        /** Clients whose current plan is a copy of this one. */
        List<UUID> activeClientIds,
        Instant updatedAt
) {}
