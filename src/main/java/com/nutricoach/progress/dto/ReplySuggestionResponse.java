package com.nutricoach.progress.dto;

import java.util.List;

/** What stands out in a check-in, and a reply for the coach to correct. Neither is stored. */
public record ReplySuggestionResponse(List<Point> points, String reply) {

    /** @param alert pain, illness or anything else the coach has to look at themselves */
    public record Point(String text, boolean alert) {}
}
