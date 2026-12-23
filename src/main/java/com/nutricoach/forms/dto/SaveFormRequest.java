package com.nutricoach.forms.dto;

import com.nutricoach.forms.entity.Form;
import com.nutricoach.forms.entity.FormQuestion;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record SaveFormRequest(
        @NotBlank(message = "Name is required")
        @Size(max = 150, message = "Name must be under 150 characters")
        String name,

        @Size(max = 1000, message = "Description must be under 1000 characters")
        String description,

        /** Fixed once the form exists. */
        @NotNull(message = "Type is required")
        Form.Type type,

        @NotEmpty(message = "Add at least one question")
        @Size(max = 50, message = "A form can have at most 50 questions")
        List<@NotNull(message = "Question is required") @Valid FormQuestion> questions,

        /** Send to every new client, or for a check-in form, use for every client without their own. */
        boolean automatic
) {}
