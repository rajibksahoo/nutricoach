package com.nutricoach.forms.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

/** @param values one entry, or several for a multiple choice question */
public record AnswerRequest(
        @NotBlank(message = "questionId is required") String questionId,
        @Size(max = 20, message = "Too many values for one question") List<String> values
) {}
