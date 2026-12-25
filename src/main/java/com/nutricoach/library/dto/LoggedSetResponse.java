package com.nutricoach.library.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record LoggedSetResponse(
        /** What was done. Differs from the planned exercise when the client swapped it. */
        UUID exerciseId,
        int setNumber,
        Integer reps,
        BigDecimal weightKg,
        Integer durationSeconds,
        BigDecimal rpe) {}
