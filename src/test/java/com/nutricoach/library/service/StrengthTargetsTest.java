package com.nutricoach.library.service;

import com.nutricoach.library.dto.SectionExerciseResponse;
import com.nutricoach.library.entity.ClientExerciseMax;
import com.nutricoach.library.entity.ClientWorkoutSet;
import com.nutricoach.library.service.StrengthTargets.Max;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class StrengthTargetsTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 12, 21);
    private static final UUID LINE = UUID.randomUUID();

    // ── The max ───────────────────────────────────────────────────────────────

    @ParameterizedTest
    @CsvSource({"100,1,100", "100,5,116.7", "80,10,106.7", "42.5,3,46.8"})
    void estimate_followsEpley(BigDecimal kg, int reps, BigDecimal expected) {
        assertThat(StrengthTargets.estimate(kg, reps)).isEqualByComparingTo(expected);
    }

    @Test
    void max_isTheBestEstimate_leavingOutLongSetsAndBodyweight() {
        Max max = StrengthTargets.max(null, List.of(set(0, 80, 5), set(0, 60, 20), set(0, 0, 8), set(1, 90, 3)));
        assertThat(max.kg()).isEqualByComparingTo("99"); // 90 x 3, not 60 x 20
        assertThat(max.estimated()).isTrue();
        assertThat(max.date()).isEqualTo(MONDAY.plusDays(1));
        assertThat(StrengthTargets.max(null, List.of(set(0, 0, 8)))).isNull();
    }

    @Test
    void max_typedIn_holdsEvenWhenLower_untilALaterSetBeatsIt() {
        ClientExerciseMax typed = ClientExerciseMax.builder().weightKg(new BigDecimal("80")).setOn(MONDAY.plusDays(2)).build();
        assertThat(StrengthTargets.max(typed, List.of(set(0, 100, 5))).kg()).isEqualByComparingTo("80");
        assertThat(StrengthTargets.max(typed, List.of(set(2, 100, 5))).kg()).isEqualByComparingTo("80");
        Max beaten = StrengthTargets.max(typed, List.of(set(3, 75, 5)));
        assertThat(beaten.kg()).isEqualByComparingTo("87.5");
        assertThat(beaten.estimated()).isTrue();
    }

    // ── Percent of max ────────────────────────────────────────────────────────

    @ParameterizedTest
    @CsvSource({"73.7,72.5", "73.8,75", "20,20", "13.4,13", "0.3,1", "101.2,100"})
    void loadable_isAWeightTheGymHas(BigDecimal kg, BigDecimal expected) {
        assertThat(StrengthTargets.loadable(kg)).isEqualByComparingTo(expected);
    }

    @Test
    void percent_isAShareOfTheMax_orSaysWhatIsMissing() {
        var target = StrengthTargets.target(line(5, 75, null, null), 3, new Max(new BigDecimal("116.7"), true, MONDAY), List.of());
        assertThat(target.kg()).isEqualByComparingTo("87.5");
        assertThat(target.why()).isEqualTo("75% of your estimated max, 116.7 kg");
        var unknown = StrengthTargets.target(line(5, 75, null, null), 3, null, List.of());
        assertThat(unknown.kg()).isNull();
        assertThat(unknown.why()).contains("Enter the most you can lift once");
    }

    // ── Going up ──────────────────────────────────────────────────────────────

    @Test
    void increase_startsAtTheCoachsWeight() {
        assertThat(next(8).kg()).isEqualByComparingTo("60");
        assertThat(StrengthTargets.target(line(8, null, "2.5", "bodyweight"), 3, null, List.of())).isNull();
        assertThat(StrengthTargets.target(line(8, null, null, "60kg"), 3, null, List.of())).isNull();
    }

    @Test
    void increase_goesUpOnlyAfterEveryRepOfEverySet() {
        assertThat(next(8, set(0, 60, 8), set(0, 60, 9), set(0, 60, 8)).kg()).isEqualByComparingTo("62.5");
        assertThat(next(8, set(0, 60, 8), set(0, 60, 8), set(0, 60, 7)).kg()).isEqualByComparingTo("60");
        assertThat(next(8, set(0, 60, 8), set(0, 60, 8)).kg()).isEqualByComparingTo("60"); // a set is missing
        // Lighter sets on the way up do not count as sets at the working weight.
        assertThat(next(8, set(0, 40, 8), set(0, 50, 8), set(0, 60, 8)).kg()).isEqualByComparingTo("60");
        // What they really lifted counts, also when it was less than planned.
        assertThat(next(8, set(0, 50, 8), set(0, 50, 8), set(0, 50, 8)).kg()).isEqualByComparingTo("52.5");
    }

    @Test
    void increase_followsTheLastDayAtSimilarReps() {
        var heavyTriples = Stream.of(set(3, 80, 3), set(3, 80, 3), set(3, 80, 3));
        var eights = Stream.of(set(0, 60, 8), set(0, 60, 8), set(0, 60, 8));
        assertThat(next(8, Stream.concat(heavyTriples, eights).toArray(ClientWorkoutSet[]::new)).kg()).isEqualByComparingTo("62.5");
        // Failing this very line badly is still the last time, not a reason to look further back and go up again.
        ClientWorkoutSet failed = set(4, 62.5, 3);
        failed.setSectionExerciseId(LINE);
        assertThat(next(8, failed, set(0, 60, 8), set(0, 60, 8), set(0, 60, 8)).kg()).isEqualByComparingTo("62.5");
    }

    private static StrengthTargets.Target next(int reps, ClientWorkoutSet... sets) {
        return StrengthTargets.target(line(reps, null, "2.5", "60kg"), 3, null, List.of(sets));
    }

    private static SectionExerciseResponse line(int reps, Integer percent, String increase, String weight) {
        return new SectionExerciseResponse(LINE, UUID.randomUUID(), "Squat", 0, 3, reps, null, null, weight, null, null, null,
                percent, increase == null ? null : new BigDecimal(increase));
    }

    private static ClientWorkoutSet set(int day, double kg, int reps) {
        return ClientWorkoutSet.builder().performedOn(MONDAY.plusDays(day)).weightKg(BigDecimal.valueOf(kg)).reps(reps)
                .sectionExerciseId(UUID.randomUUID()).build();
    }
}
