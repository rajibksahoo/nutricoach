package com.nutricoach.progress.dto;

import com.nutricoach.forms.dto.AnswerRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record CreateCheckInRequest(

        @NotNull(message = "Check-in date is required")
        LocalDate checkInDate,

        /** Left out by clients who have no meal plan. */
        UUID mealPlanId,

        @Min(value = 0, message = "Adherence must be between 0 and 100")
        @Max(value = 100, message = "Adherence must be between 0 and 100")
        Integer adherencePercent,

        @Size(max = 1000, message = "Notes must be under 1000 characters")
        String clientNotes,

        @Size(max = 1000, message = "Notes must be under 1000 characters")
        String coachNotes,

        /** Answers to the coach's own questions. Only read from clients. */
        @Size(max = 50, message = "Too many answers")
        List<@NotNull(message = "Answer is required") @Valid AnswerRequest> answers
) {}
