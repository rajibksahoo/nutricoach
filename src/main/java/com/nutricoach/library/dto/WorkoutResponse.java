package com.nutricoach.library.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record WorkoutResponse(
        UUID id,
        String name,
        String description,
        Integer estimatedDurationMinutes,
        List<String> tags,
        List<WorkoutSectionResponse> sections,
        /** Set when this is one client's own copy, not a library workout. */
        UUID clientId,
        Instant createdAt,
        Instant updatedAt) {}
