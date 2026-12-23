package com.nutricoach.habits.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record AssignTaskRequest(
        @NotEmpty(message = "Choose at least one client")
        @Size(max = 500, message = "Assign to at most 500 clients at a time")
        List<@NotNull(message = "Client is required") UUID> clientIds,

        /** Tasks only. */
        LocalDate dueDate
) {}
