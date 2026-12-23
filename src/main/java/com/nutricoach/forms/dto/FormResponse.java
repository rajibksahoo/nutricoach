package com.nutricoach.forms.dto;

import com.nutricoach.forms.entity.Form;
import com.nutricoach.forms.entity.FormQuestion;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record FormResponse(
        UUID id,
        String name,
        String description,
        Form.Type type,
        List<FormQuestion> questions,
        boolean automatic,
        Instant updatedAt
) {}
