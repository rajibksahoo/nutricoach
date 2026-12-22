package com.nutricoach.plans.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

public record AssignMealPlanRequest(
        @NotEmpty(message = "Pick at least one client")
        @Size(max = 200, message = "Assign to at most 200 clients at a time")
        List<@NotNull UUID> clientIds
) {}
