package com.nutricoach.progress.dto;

import com.nutricoach.library.dto.WorkoutsDoneResponse;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** A check-in with what else happened since the one before it. */
public record CheckInReviewResponse(
        CheckInResponse checkIn,
        String clientName,
        Instant sentAt,
        /** Null for a client's first check-in. */
        LocalDate previousDate,
        Integer previousAdherencePercent,
        /** First day covered: the day after the previous check-in, or a week for the first one. */
        LocalDate from,
        /** Null when the client has never logged a weight. */
        Weight weight,
        WorkoutsDoneResponse workouts,
        /** The newest set taken in this period. */
        List<ClientPhotoResponse> photos,
        /** The newest set from before it. Empty when there is nothing to compare with. */
        List<ClientPhotoResponse> previousPhotos
) {
    /**
     * @param date       may lie before {@code from}, when nothing was logged in this period
     * @param previousKg what it was at the previous check-in. Null without a newer weight to compare
     */
    public record Weight(BigDecimal kg, LocalDate date, BigDecimal previousKg, LocalDate previousDate) {}
}
