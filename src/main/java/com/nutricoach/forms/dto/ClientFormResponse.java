package com.nutricoach.forms.dto;

import com.nutricoach.forms.entity.FormAnswer;
import com.nutricoach.forms.entity.FormQuestion;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A questionnaire one client was sent. {@code submittedAt} and {@code answers} are missing until it is filled in. */
public record ClientFormResponse(
        UUID id,
        UUID formId,
        String name,
        String description,
        List<FormQuestion> questions,
        List<FormAnswer> answers,
        Instant createdAt,
        Instant submittedAt
) {}
