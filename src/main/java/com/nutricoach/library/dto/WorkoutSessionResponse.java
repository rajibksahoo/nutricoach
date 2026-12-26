package com.nutricoach.library.dto;

import com.nutricoach.library.entity.WorkoutSection;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Everything a client needs to do one workout: how each exercise is done, the targets, and last time's numbers. */
public record WorkoutSessionResponse(
        UUID workoutId,
        String workoutName,
        String description,
        String programName,
        LocalDate date,
        String notes,
        boolean completed,
        /** What the client said afterwards. */
        Integer rating,
        String clientNote,
        List<SessionSection> sections) {

    public record SessionSection(
            String name,
            WorkoutSection.Format format,
            /** How to do the block, e.g. "Superset · 3 rounds". Null for ordinary sets. */
            String formatLabel,
            Integer rounds,
            Integer durationSeconds,
            String description,
            List<SessionExercise> exercises) {}

    public record SessionExercise(
            UUID sectionExerciseId,
            UUID exerciseId,
            String name,
            String videoUrl,
            String instructions,
            String coachNotes,
            /** How many sets to offer, taken from the block's rounds when it is done in rounds. */
            int setCount,
            /** Ready to show, e.g. "100kg x 10". */
            String target,
            Integer reps,
            Integer durationSeconds,
            /** Already worked out for this client when it follows from their max or their last workout. */
            String weight,
            /** Where the weight comes from, ready to show. Null when the coach simply set one. */
            String weightNote,
            /** The weight is a share of this client's max, which they can type in. */
            Integer percentOfMax,
            Integer restSeconds,
            String tempo,
            BigDecimal rpe,
            List<LoggedSetResponse> logged,
            LocalDate lastDate,
            List<LoggedSetResponse> lastSets,
            /** What can be done instead, best first. Sent along so a swap works without internet. */
            List<SwapOption> swaps) {}

    public record SwapOption(
            UUID exerciseId,
            String name,
            String equipment,
            String videoUrl,
            String instructions,
            /** Without the coach's weight, which was meant for the planned exercise. */
            String target,
            LocalDate lastDate,
            List<LoggedSetResponse> lastSets) {}
}
