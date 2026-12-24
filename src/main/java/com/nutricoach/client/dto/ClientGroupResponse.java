package com.nutricoach.client.dto;

import java.util.List;
import java.util.UUID;

public record ClientGroupResponse(UUID id, String name, List<UUID> clientIds) {}
