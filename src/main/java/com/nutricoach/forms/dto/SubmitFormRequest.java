package com.nutricoach.forms.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record SubmitFormRequest(
        @NotNull(message = "Answers are required")
        @Size(max = 50, message = "Too many answers")
        List<@NotNull(message = "Answer is required") @Valid AnswerRequest> answers
) {}
