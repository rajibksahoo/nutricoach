package com.nutricoach.library.service;

import com.nutricoach.library.dto.ProgramDraft.DraftSuggestion;
import com.nutricoach.library.entity.Exercise;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class ExerciseNamesTest {

    private static final List<Exercise> BUILT_IN = Stream.of("Dumbbell bench press", "Bench press", "Romanian deadlift",
            "Pull-up", "Lat pulldown", "Back squat", "Front squat", "Goblet squat", "Overhead press", "Dumbbell fly",
            "Crunch", "Cat-cow", "Jump squat").map(n -> exercise(n, null)).toList();

    @ParameterizedTest
    @CsvSource({"DB Bench Presses,Dumbbell bench press", "bench press (dumbbell),Dumbbell bench press", "RDL,Romanian deadlift",
            "Pull Ups,Pull-up", "pullups,Pull-up", "Lat Pull-Downs,Lat pulldown", "Squat - back,Back squat", "OHP,Overhead press",
            "Dumbbell flies,Dumbbell fly", "Crunches,Crunch", "CAT COW,Cat-cow"})
    void find_ignoresOrderPluralsAndShortForms(String written, String ours) {
        assertThat(ExerciseNames.of(BUILT_IN).find(written).getName()).isEqualTo(ours);
    }

    /** A close name is still another exercise. */
    @ParameterizedTest
    @ValueSource(strings = {"Squat", "Incline bench press", "Barbell bench press", "Single-leg Romanian deadlift", "---", ""})
    void find_neverGuesses(String written) {
        assertThat(ExerciseNames.of(BUILT_IN).find(written)).isNull();
    }

    @Test
    void find_prefersTheCoachsOwn() {
        Exercise own = exercise("Bench Press", UUID.randomUUID());
        assertThat(ExerciseNames.of(Stream.concat(BUILT_IN.stream(), Stream.of(own)).toList()).find("bench press")).isSameAs(own);
    }

    @Test
    void similar_startsWithTheClosest_andIsEmptyWhenNothingIsShared() {
        ExerciseNames names = ExerciseNames.of(BUILT_IN);
        assertThat(names.similar("Incline bench press")).extracting(DraftSuggestion::name)
                .startsWith("Bench press", "Dumbbell bench press").hasSize(3);
        assertThat(names.similar("Landmine twist")).isEmpty();
    }

    private static Exercise exercise(String name, UUID coachId) {
        Exercise e = Exercise.builder().name(name).coachId(coachId).build();
        ReflectionTestUtils.setField(e, "id", UUID.randomUUID());
        return e;
    }
}
