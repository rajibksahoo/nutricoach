package com.nutricoach.client.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.Set;
import java.util.UUID;

/** The whole group: its name and everyone in it. */
public record SaveClientGroupRequest(
        @NotBlank(message = "Give the group a name")
        @Size(max = 60, message = "A group name must be 60 characters or fewer")
        String name,

        @NotNull(message = "clientIds is required")
        Set<@NotNull UUID> clientIds
) {}
