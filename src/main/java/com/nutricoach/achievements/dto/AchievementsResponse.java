package com.nutricoach.achievements.dto;

import java.time.LocalDate;
import java.util.List;

/** What a client has kept up. Worked out from their logs, so correcting a log corrects this too. */
public record AchievementsResponse(
        /** Weeks in a row, Monday to Sunday, with at least one workout. This week only counts once there is one. */
        int weekStreak,
        int bestWeekStreak,
        int workoutsThisWeek,
        int workouts,
        List<Badge> badges) {

    public record Badge(
            String key,
            String name,
            /** What it takes, e.g. "Finish 10 workouts". */
            String how,
            int progress,
            int goal,
            /** Null until earned. */
            LocalDate earnedOn) {}
}
