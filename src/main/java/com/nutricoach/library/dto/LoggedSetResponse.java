package com.nutricoach.library.dto;

import java.math.BigDecimal;

public record LoggedSetResponse(
        int setNumber,
        Integer reps,
        BigDecimal weightKg,
        Integer durationSeconds,
        BigDecimal rpe) {}
