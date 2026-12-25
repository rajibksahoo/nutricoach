package com.nutricoach.health.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record SaveHealthRequest(
        @NotNull(message = "Days are required")
        @Size(max = 31, message = "Send at most 31 days")
        List<@NotNull @Valid HealthDay> days) {}
