package com.nutricoach.library.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** The most a client can lift once. */
public record ExerciseMaxResponse(
        UUID exerciseId,
        String exerciseName,
        BigDecimal weightKg,
        /** Worked out from a logged set, rather than typed in. */
        boolean estimated,
        LocalDate date) {}
