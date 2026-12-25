package com.nutricoach.library.service;

import com.nutricoach.library.dto.SectionExerciseResponse;
import com.nutricoach.library.dto.WorkoutSectionResponse;
import com.nutricoach.library.entity.WorkoutSection.Format;

import java.math.BigDecimal;

/** How a planned exercise or block reads to a person. Shared so web, Android and the coach's log always agree. */
final class WorkoutTargets {

    private WorkoutTargets() {}

    /** "100kg x 10", "75% of max x 5", "12 reps", "30s", or a dash when the coach set nothing. */
    static String of(SectionExerciseResponse ex) {
        if (ex.percentOfMax() != null) {
            return ex.percentOfMax() + "% of max" + (ex.reps() == null ? "" : " x " + ex.reps());
        }
        if (ex.weight() != null && !ex.weight().isBlank() && ex.reps() != null) {
            return ex.weight() + " x " + ex.reps();
        }
        return withoutWeight(ex);
    }

    /** With the weight worked out for one client. */
    static String of(SectionExerciseResponse ex, BigDecimal kg) {
        return kg == null ? of(ex) : StrengthTargets.text(kg) + "kg" + (ex.reps() == null ? "" : " x " + ex.reps());
    }

    /** For an exercise done instead: the coach's weight was meant for the planned one. */
    static String withoutWeight(SectionExerciseResponse ex) {
        if (ex.reps() != null) return ex.reps() + " reps";
        if (ex.durationSeconds() != null) return ex.durationSeconds() + "s";
        return "—";
    }

    /** "Superset · 3 rounds", "AMRAP · 12 min". Null for ordinary sets. */
    static String formatLabel(WorkoutSectionResponse s) {
        String name = switch (s.format()) {
            case STRAIGHT -> null;
            case SUPERSET -> "Superset";
            case CIRCUIT -> "Circuit";
            case INTERVAL -> "Intervals";
            case AMRAP -> "AMRAP";
            case EMOM -> "EMOM";
        };
        if (name == null) return null;
        StringBuilder label = new StringBuilder(name);
        if (s.rounds() != null) label.append(" · ").append(s.rounds()).append(s.rounds() == 1 ? " round" : " rounds");
        if (s.durationSeconds() != null) {
            int min = s.durationSeconds() / 60, sec = s.durationSeconds() % 60;
            label.append(" · ").append(min > 0 ? min + " min" : "").append(min > 0 && sec > 0 ? " " : "")
                    .append(sec > 0 ? sec + " s" : "");
        }
        return label.toString();
    }

    /** What the coach planned: in a block done in rounds, one set per round. Null when they set nothing. */
    static Integer plannedSets(WorkoutSectionResponse s, SectionExerciseResponse ex) {
        return s.format() != Format.STRAIGHT && s.rounds() != null ? s.rounds() : ex.sets();
    }

    /** How many sets to offer the client. */
    static int setCount(WorkoutSectionResponse s, SectionExerciseResponse ex) {
        Integer sets = plannedSets(s, ex);
        return sets == null ? 1 : Math.clamp(sets, 1, 50);
    }
}
