package com.nutricoach.achievements.service;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class WeekStreakTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 12, 21);

    private static AchievementService.Weeks weeks(LocalDate today, int... daysFromMonday) {
        return AchievementService.weeks(IntStream.of(daysFromMonday).sorted().mapToObj(MONDAY::plusDays).toList(), today);
    }

    @Test
    void restDaysAndSeveralWorkoutsInAWeek_makeNoDifference() {
        // Monday, then the Sunday of the next week: 13 days apart, but no week without a workout.
        assertThat(weeks(MONDAY.plusDays(13), 0, 2, 13).current()).isEqualTo(2);
    }

    @Test
    void aWeekThatIsStillOpen_doesNotEndIt() {
        assertThat(weeks(MONDAY.plusDays(13), 0).current()).isEqualTo(1);
        assertThat(weeks(MONDAY.plusDays(14), 0).current()).isZero();
    }

    @Test
    void theBestRun_isKeptAfterItEnds_withTheDayEachWeekCounted() {
        var weeks = weeks(MONDAY, -28, -27, -20, -14, 0);
        assertThat(weeks.current()).isEqualTo(1);
        assertThat(weeks.best()).isEqualTo(List.of(MONDAY.minusDays(28), MONDAY.minusDays(20), MONDAY.minusDays(14)));
        assertThat(weeks(MONDAY).best()).isEmpty();
    }
}
