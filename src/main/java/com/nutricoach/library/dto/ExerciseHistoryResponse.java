package com.nutricoach.library.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record ExerciseHistoryResponse(
        UUID exerciseId,
        String exerciseName,
        PersonalBestResponse best,
        /** Newest first. */
        List<HistoryDay> days) {

    public record HistoryDay(LocalDate date, List<LoggedSetResponse> sets) {}
}
