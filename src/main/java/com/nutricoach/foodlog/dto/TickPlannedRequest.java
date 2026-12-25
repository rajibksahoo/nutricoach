package com.nutricoach.foodlog.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

/** Ticks off planned foods, a whole meal at once if need be. */
public record TickPlannedRequest(
        @NotNull(message = "Pick a day") LocalDate date,
        @NotEmpty(message = "Pick at least one food") @Size(max = 60) Set<@NotNull UUID> mealItemIds) {}
