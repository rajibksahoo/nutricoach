package com.nutricoach.library.service;

import com.nutricoach.library.entity.Exercise;

import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What a client can do instead when a machine is taken or a movement hurts: exercises that train
 * the same muscle in the same way. Works only from what is filled in on the exercise, so one the
 * coach saved without a muscle or a movement has nothing to offer.
 */
final class ExerciseSwaps {

    static final int MAX = 12;
    /** With fewer real matches than this, the same movement for another muscle is offered too. */
    private static final int ENOUGH = 3;
    private static final int LOOSE = 3;
    private static final Set<String> UNLOADED = Set.of("bodyweight", "resistance band", "box", "skipping rope");

    private ExerciseSwaps() {}

    private record Ranked(Exercise exercise, int match, boolean loadDiffers) {}

    /** Best first. Takes turns between kinds of equipment, so one busy corner of the gym does not fill the list. */
    static List<Exercise> forExercise(Exercise planned, List<Exercise> available, Collection<UUID> inWorkout) {
        List<Ranked> ranked = available.stream()
                .filter(e -> !e.getId().equals(planned.getId()) && !inWorkout.contains(e.getId()))
                .map(e -> new Ranked(e, match(planned, e), isLoaded(planned) != isLoaded(e)))
                .filter(r -> r.match() >= 0)
                .sorted(Comparator.comparing((Ranked r) -> r.exercise().getCoachId() == null)
                        .thenComparing(r -> r.exercise().getName(), String.CASE_INSENSITIVE_ORDER))
                .toList();

        Map<String, Integer> seen = new HashMap<>();
        Map<Ranked, Integer> turn = new HashMap<>();
        ranked.forEach(r -> turn.put(r, seen.merge(
                r.match() + "|" + r.loadDiffers() + "|" + lower(r.exercise().getEquipment()), 1, Integer::sum)));
        long close = ranked.stream().filter(r -> r.match() < LOOSE).count();
        return ranked.stream()
                .filter(r -> r.match() < LOOSE || close < ENOUGH)
                .sorted(Comparator.comparingInt(Ranked::match).thenComparing(Ranked::loadDiffers)
                        .thenComparing(turn::get)
                        // The rack or machine may be what is taken.
                        .thenComparing(r -> same(planned.getEquipment(), r.exercise().getEquipment())))
                .limit(MAX).map(Ranked::exercise).toList();
    }

    /** 0 is the closest, -1 is no match. */
    private static int match(Exercise a, Exercise b) {
        boolean muscle = same(a.getMuscleGroup(), b.getMuscleGroup());
        boolean movement = same(a.getMovementPattern(), b.getMovementPattern());
        boolean category = a.getCategory() == b.getCategory();
        if (muscle && movement) return category ? 0 : 1;
        if (!category) return -1;
        return muscle ? 2 : movement ? LOOSE : -1;
    }

    private static boolean same(String a, String b) {
        return !lower(a).isEmpty() && lower(a).equals(lower(b));
    }

    private static boolean isLoaded(Exercise e) {
        return !lower(e.getEquipment()).isEmpty() && !UNLOADED.contains(lower(e.getEquipment()));
    }

    private static String lower(String s) {
        return s == null ? "" : s.trim().toLowerCase();
    }
}
