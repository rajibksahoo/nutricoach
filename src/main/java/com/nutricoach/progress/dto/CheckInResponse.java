package com.nutricoach.progress.dto;

import com.nutricoach.forms.entity.FormAnswer;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record CheckInResponse(
        UUID id,
        UUID clientId,
        UUID mealPlanId,
        LocalDate checkInDate,
        Integer adherencePercent,
        String clientNotes,
        String coachNotes,
        /** Answers to the coach's own questions, missing when there were none. */
        List<FormAnswer> answers
) {}
