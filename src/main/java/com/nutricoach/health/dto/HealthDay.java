package com.nutricoach.health.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

/** One day from the phone, both as sent and as shown. Leave out what it does not know. */
public record HealthDay(
        @NotNull(message = "Date is required") LocalDate date,
        @Min(0) @Max(200_000) Integer steps,
        /** Of the night that ended on this day. */
        @Min(0) @Max(1_440) Integer sleepMinutes) {}
