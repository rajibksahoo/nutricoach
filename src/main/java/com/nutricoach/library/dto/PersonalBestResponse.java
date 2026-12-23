package com.nutricoach.library.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** The best set of one exercise: heaviest, then most reps, then longest. */
public record PersonalBestResponse(
        UUID exerciseId,
        String exerciseName,
        BigDecimal weightKg,
        Integer reps,
        Integer durationSeconds,
        LocalDate date) {}
