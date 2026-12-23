package com.nutricoach.forms.entity;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * One question of a form, stored inside the form as JSON.
 *
 * @param id         filled in by the server when the coach adds the question
 * @param options    the choices, for the two choice types only
 * @param alertOnYes points a "Yes" out to the coach, for health questions
 */
public record FormQuestion(
        String id,
        @NotNull(message = "Every question needs a type") Type type,
        @NotBlank(message = "Every question needs some text")
        @Size(max = 300, message = "Questions must be under 300 characters") String label,
        boolean required,
        @Size(max = 20, message = "A question can have at most 20 choices")
        List<@NotBlank(message = "Choices can't be empty") @Size(max = 100, message = "Choices must be under 100 characters") String> options,
        boolean alertOnYes
) {
    public enum Type { SHORT_TEXT, LONG_TEXT, NUMBER, YES_NO, SCALE, SINGLE_CHOICE, MULTI_CHOICE }
}
