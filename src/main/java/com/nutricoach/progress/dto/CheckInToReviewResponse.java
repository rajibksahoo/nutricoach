package com.nutricoach.progress.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** One check-in waiting for the coach. */
public record CheckInToReviewResponse(
        UUID id,
        UUID clientId,
        String clientName,
        LocalDate checkInDate,
        Instant sentAt
) {}
