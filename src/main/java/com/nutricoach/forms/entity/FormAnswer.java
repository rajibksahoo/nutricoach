package com.nutricoach.forms.entity;

import java.util.List;

/**
 * An answer kept together with the question as it was asked, stored as JSON.
 *
 * @param values one entry, or several for a multiple choice question
 * @param alert  the client said "Yes" to a question the coach wanted pointed out
 */
public record FormAnswer(String questionId, String label, FormQuestion.Type type, List<String> values, boolean alert) {
}
