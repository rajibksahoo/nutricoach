package com.nutricoach.library.service;

import com.nutricoach.library.dto.ProgramDraft.DraftSuggestion;
import com.nutricoach.library.entity.Exercise;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Finds a coach's exercise by the name someone else gave it. "DB Bench Presses" is our "Dumbbell bench press": word
 * order, plurals and common short forms don't matter. Everything else does, so nothing is matched by guessing.
 */
public final class ExerciseNames {

    private static final int SUGGESTIONS = 3;
    private static final Map<String, String> SHORT_FORMS = Map.ofEntries(
            Map.entry("db", "dumbbell"), Map.entry("bb", "barbell"), Map.entry("kb", "kettlebell"),
            Map.entry("bw", "bodyweight"), Map.entry("rdl", "romanian deadlift"), Map.entry("ohp", "overhead press"),
            Map.entry("pullup", "pull up"), Map.entry("pushup", "push up"), Map.entry("chinup", "chin up"),
            Map.entry("situp", "sit up"), Map.entry("stepup", "step up"), Map.entry("pulldown", "pull down"),
            Map.entry("pushdown", "push down"), Map.entry("flye", "fly"), Map.entry("flie", "fly"));

    private final Map<Set<String>, Exercise> byWords = new HashMap<>();

    /** The coach's own exercise wins over a built-in one with the same name. */
    public static ExerciseNames of(Collection<Exercise> exercises) {
        ExerciseNames names = new ExerciseNames();
        exercises.stream().sorted(Comparator.comparing((Exercise e) -> e.getCoachId() == null)
                        .thenComparing(Exercise::getName, String.CASE_INSENSITIVE_ORDER))
                .forEach(e -> names.byWords.putIfAbsent(words(e.getName()), e));
        return names;
    }

    /** Null when there is none by that name. */
    public Exercise find(String name) {
        Set<String> words = words(name);
        return words.isEmpty() ? null : byWords.get(words);
    }

    /** The exercises that share the most words with a name, best first. */
    public List<DraftSuggestion> similar(String name) {
        Set<String> words = words(name);
        record Scored(Exercise exercise, double score) {}
        return byWords.entrySet().stream()
                .map(e -> new Scored(e.getValue(), shared(words, e.getKey())))
                .filter(s -> s.score() > 0)
                .sorted(Comparator.comparingDouble(Scored::score).reversed()
                        .thenComparing(s -> s.exercise().getName().length()).thenComparing(s -> s.exercise().getName()))
                .limit(SUGGESTIONS).map(s -> new DraftSuggestion(s.exercise().getId(), s.exercise().getName())).toList();
    }

    private static double shared(Set<String> a, Set<String> b) {
        long both = a.stream().filter(b::contains).count();
        return (double) both / (a.size() + b.size() - both);
    }

    static Set<String> words(String name) {
        return Arrays.stream(name.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")).filter(w -> !w.isEmpty())
                .map(ExerciseNames::singular)
                .flatMap(w -> Arrays.stream(SHORT_FORMS.getOrDefault(w, w).split(" ")))
                .collect(Collectors.toSet());
    }

    private static String singular(String word) {
        if (word.length() > 4 && (word.endsWith("sses") || word.endsWith("ches"))) return word.substring(0, word.length() - 2);
        return word.length() > 2 && word.endsWith("s") && !word.endsWith("ss") ? word.substring(0, word.length() - 1) : word;
    }
}
