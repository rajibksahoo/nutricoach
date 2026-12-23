package com.nutricoach.forms.service;

import com.nutricoach.common.exception.NutriCoachException;
import com.nutricoach.forms.dto.AnswerRequest;
import com.nutricoach.forms.entity.FormAnswer;
import com.nutricoach.forms.entity.FormQuestion;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Checks what a client answered against the questions they were asked. */
public final class FormAnswers {

    public static final String YES = "Yes";
    public static final String NO = "No";
    private static final int SHORT_TEXT_MAX = 300;
    private static final int LONG_TEXT_MAX = 2000;

    private FormAnswers() {}

    /**
     * Pairs every question with its answer. A question left empty is kept with no values, so the
     * coach can see it was skipped. Answers to questions that are not on the form are ignored.
     */
    public static List<FormAnswer> check(List<FormQuestion> questions, List<AnswerRequest> answers) {
        Map<String, List<String>> given = new HashMap<>();
        if (answers != null) {
            answers.forEach(a -> given.put(a.questionId(), clean(a.values())));
        }
        return questions.stream().map(q -> {
            List<String> values = given.getOrDefault(q.id(), List.of());
            if (values.isEmpty()) {
                if (q.required()) throw NutriCoachException.badRequest("Please answer: " + q.label());
            } else if (!isValid(q, values)) {
                throw NutriCoachException.badRequest("Please check your answer to: " + q.label());
            }
            boolean alert = q.type() == FormQuestion.Type.YES_NO && q.alertOnYes() && values.contains(YES);
            return new FormAnswer(q.id(), q.label(), q.type(), values, alert);
        }).toList();
    }

    /** " · 2 answers to check", or nothing when no answer needs the coach's attention. */
    public static String alertSummary(List<FormAnswer> answers) {
        long alerts = answers == null ? 0 : answers.stream().filter(FormAnswer::alert).count();
        return alerts == 0 ? "" : " · " + alerts + (alerts == 1 ? " answer to check" : " answers to check");
    }

    private static List<String> clean(List<String> values) {
        if (values == null) return List.of();
        return values.stream().filter(Objects::nonNull).map(String::strip).filter(v -> !v.isEmpty()).distinct().toList();
    }

    private static boolean isValid(FormQuestion q, List<String> values) {
        if (q.type() == FormQuestion.Type.MULTI_CHOICE) return q.options().containsAll(values);
        if (values.size() > 1) return false;
        String value = values.getFirst();
        return switch (q.type()) {
            case SHORT_TEXT -> value.length() <= SHORT_TEXT_MAX;
            case LONG_TEXT -> value.length() <= LONG_TEXT_MAX;
            case NUMBER -> isNumber(value);
            case SCALE -> value.matches("[1-9]|10");
            case YES_NO -> value.equals(YES) || value.equals(NO);
            case SINGLE_CHOICE, MULTI_CHOICE -> q.options().contains(value);
        };
    }

    private static boolean isNumber(String value) {
        if (value.length() > 20) return false;
        try {
            new BigDecimal(value);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }
}
