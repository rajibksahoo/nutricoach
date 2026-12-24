package com.nutricoach.client.dto;

import jakarta.validation.constraints.NotNull;

import java.util.Set;
import java.util.UUID;

public record SetClientGroupsRequest(@NotNull(message = "groupIds is required") Set<@NotNull UUID> groupIds) {}
