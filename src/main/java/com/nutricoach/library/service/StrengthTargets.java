package com.nutricoach.library.service;

import com.nutricoach.library.dto.SectionExerciseResponse;
import com.nutricoach.library.entity.ClientExerciseMax;
import com.nutricoach.library.entity.ClientWorkoutSet;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** The weight one client should use, from what they have lifted. Only arithmetic: no database. */
final class StrengthTargets {

    /** Older sets say little about what someone can lift today, for example after a long break. */
    static final int DAYS_BACK = 90;
    /** Beyond this many reps a set says more about endurance, and the estimate goes wild. */
    private static final int MOST_REPS_TO_ESTIMATE = 10;
    /** Sets of 3 say little about the weight for sets of 12. */
    private static final int SIMILAR_REPS = 2;
    private static final BigDecimal SMALLEST_PLATES = new BigDecimal("2.5");
    private static final BigDecimal LIGHT = BigDecimal.valueOf(20);
    private static final Pattern PLAIN_WEIGHT = Pattern.compile("\\s*(\\d+(?:\\.\\d+)?)\\s*(?:kgs?)?\\s*", Pattern.CASE_INSENSITIVE);

    private StrengthTargets() {}

    record Max(BigDecimal kg, boolean estimated, LocalDate date) {}

    /** @param why shown to the client. {@code kg} is null when there is nothing to work it out from yet. */
    record Target(BigDecimal kg, String why) {}

    /** A typed-in max holds, up or down, until a set from a later day beats it. Null when nothing is known. */
    static Max max(ClientExerciseMax typed, Collection<ClientWorkoutSet> recent) {
        Max best = typed == null ? null : new Max(typed.getWeightKg(), false, typed.getSetOn());
        for (ClientWorkoutSet s : recent) {
            if (!weighted(s) || s.getReps() == null || s.getReps() < 1 || s.getReps() > MOST_REPS_TO_ESTIMATE) continue;
            if (typed != null && !s.getPerformedOn().isAfter(typed.getSetOn())) continue;
            BigDecimal estimate = estimate(s.getWeightKg(), s.getReps());
            if (best == null || estimate.compareTo(best.kg()) > 0) best = new Max(estimate, true, s.getPerformedOn());
        }
        return best;
    }

    /** Epley's formula. */
    static BigDecimal estimate(BigDecimal kg, int reps) {
        if (reps == 1) return kg.stripTrailingZeros();
        return kg.multiply(BigDecimal.valueOf(30L + reps)).divide(BigDecimal.valueOf(30), 1, RoundingMode.HALF_UP);
    }

    /** @return null for a line without a rule, which keeps the coach's own weight */
    static Target target(SectionExerciseResponse line, int sets, Max max, Collection<ClientWorkoutSet> recent) {
        if (line.percentOfMax() != null) return share(line.percentOfMax(), max);
        if (line.increaseKg() != null && line.reps() != null) return next(line, sets, recent);
        return null;
    }

    private static Target share(int percent, Max max) {
        if (max == null) return new Target(null, percent + "% of your max. Enter the most you can lift once to see the weight.");
        BigDecimal kg = max.kg().multiply(BigDecimal.valueOf(percent)).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        return new Target(loadable(kg), percent + "% of your " + (max.estimated() ? "estimated max" : "max") + ", " + text(max.kg()) + " kg");
    }

    /** What plates and dumbbells allow. */
    static BigDecimal loadable(BigDecimal kg) {
        BigDecimal step = kg.compareTo(LIGHT) < 0 ? BigDecimal.ONE : SMALLEST_PLATES;
        return kg.divide(step, 0, RoundingMode.HALF_UP).max(BigDecimal.ONE).multiply(step);
    }

    /** More once every planned set was done with all its reps, and otherwise the same again. */
    private static Target next(SectionExerciseResponse line, int planned, Collection<ClientWorkoutSet> recent) {
        for (List<ClientWorkoutSet> day : recent.stream().filter(StrengthTargets::weighted).collect(Collectors.groupingBy(
                ClientWorkoutSet::getPerformedOn, TreeMap::new, Collectors.toList())).descendingMap().values()) {
            BigDecimal heaviest = day.stream().map(ClientWorkoutSet::getWeightKg).max(BigDecimal::compareTo).orElseThrow();
            List<ClientWorkoutSet> top = day.stream().filter(s -> s.getWeightKg().compareTo(heaviest) == 0).toList();
            // This very line always counts, however few reps they managed.
            boolean comparable = top.stream().anyMatch(s -> s.getSectionExerciseId().equals(line.id())
                    || (s.getReps() != null && Math.abs(s.getReps() - line.reps()) <= SIMILAR_REPS));
            if (!comparable) continue;
            long complete = top.stream().filter(s -> s.getReps() != null && s.getReps() >= line.reps()).count();
            return complete >= planned
                    ? new Target(heaviest.add(line.increaseKg()), text(line.increaseKg()) + " kg more: you got every rep last time")
                    : new Target(heaviest, "Same as last time. It goes up once you get every rep of every set.");
        }
        BigDecimal start = plain(line.weight());
        return start == null ? null : new Target(start, "Your starting weight. It goes up once you get every rep of every set.");
    }

    /** "60kg" as a number. Null for anything else, such as "bodyweight" or "RPE 8". */
    private static BigDecimal plain(String weight) {
        Matcher m = PLAIN_WEIGHT.matcher(weight == null ? "" : weight);
        return m.matches() ? new BigDecimal(m.group(1)) : null;
    }

    private static boolean weighted(ClientWorkoutSet s) {
        return s.getWeightKg() != null && s.getWeightKg().signum() > 0;
    }

    static String text(BigDecimal kg) {
        return kg.stripTrailingZeros().toPlainString();
    }

    static Map<UUID, List<ClientWorkoutSet>> byExercise(Collection<ClientWorkoutSet> sets) {
        return sets.stream().collect(Collectors.groupingBy(ClientWorkoutSet::getExerciseId));
    }
}
