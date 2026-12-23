package com.nutricoach.forms.dto;

import com.nutricoach.forms.entity.FormQuestion;

import java.util.List;

/** The coach's own check-in questions for a client. Empty when there are none. */
public record CheckInQuestionsResponse(String description, List<FormQuestion> questions) {}
