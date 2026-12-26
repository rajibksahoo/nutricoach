package com.nutricoach.achievements.service;

import com.nutricoach.achievements.dto.AchievementsResponse;
import com.nutricoach.achievements.dto.AchievementsResponse.Badge;
import com.nutricoach.client.repository.ClientRepository;
import com.nutricoach.common.exception.NutriCoachException;
import com.nutricoach.foodlog.repository.ClientFoodLogRepository;
import com.nutricoach.habits.repository.ClientTaskLogRepository;
import com.nutricoach.library.entity.ClientWorkoutCompletion;
import com.nutricoach.library.repository.ClientWorkoutCompletionRepository;
import com.nutricoach.library.repository.ClientWorkoutSetRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Streaks and badges. Nothing is stored. */
@Service
@RequiredArgsConstructor
public class AchievementService {

    private final ClientWorkoutCompletionRepository completionRepository;
    private final ClientWorkoutSetRepository setRepository;
    private final ClientFoodLogRepository foodLogRepository;
    private final ClientTaskLogRepository taskLogRepository;
    private final ClientRepository clientRepository;

    @Transactional(readOnly = true)
    public AchievementsResponse forClient(UUID clientId, UUID coachId) {
        clientRepository.findByIdAndCoachIdAndDeletedAtIsNull(clientId, coachId)
                .orElseThrow(() -> NutriCoachException.notFound("Client not found"));
        List<LocalDate> workouts = completionRepository.findByCoachIdAndClientIdAndDeletedAtIsNull(coachId, clientId).stream()
                .map(ClientWorkoutCompletion::getWorkoutDate).sorted().toList();
        List<LocalDate> food = foodLogRepository.findDays(coachId, clientId);
        List<LocalDate> habits = taskLogRepository.findDoneDays(coachId, clientId);
        LocalDate record = setRepository.findFirstRecord(coachId, clientId);
        Weeks weeks = weeks(workouts, LocalDate.now());

        List<Badge> badges = new ArrayList<>();
        badges.add(count("WORKOUTS_1", "First workout", "Finish a workout", 1, workouts));
        for (int goal : new int[]{10, 25, 50, 100}) {
            badges.add(count("WORKOUTS_" + goal, goal + " workouts", "Finish " + goal + " workouts", goal, workouts));
        }
        for (int goal : new int[]{4, 12, 26}) {
            badges.add(count("WEEKS_" + goal, goal + " weeks in a row", "Train every week for " + goal + " weeks", goal, weeks.best()));
        }
        badges.add(count("FIRST_RECORD", "Stronger", "Lift more than ever before on any exercise", 1,
                record == null ? List.of() : List.of(record)));
        for (int goal : new int[]{7, 30}) {
            badges.add(count("FOOD_" + goal, goal + " days of food", "Log your food on " + goal + " days", goal, food));
        }
        for (int goal : new int[]{7, 30}) {
            badges.add(count("HABITS_" + goal, goal + " days of habits", "Do a habit on " + goal + " days", goal, habits));
        }
        LocalDate monday = monday(LocalDate.now());
        return new AchievementsResponse(weeks.current(), weeks.best().size(),
                (int) workouts.stream().filter(d -> !d.isBefore(monday)).count(), workouts.size(), badges);
    }

    /** Earned on the day the goal was reached. */
    private static Badge count(String key, String name, String how, int goal, List<LocalDate> days) {
        return new Badge(key, name, how, Math.min(days.size(), goal), goal, days.size() < goal ? null : days.get(goal - 1));
    }

    /** @param best for each week of the longest run, the day of its first workout; of equal runs the first */
    record Weeks(int current, List<LocalDate> best) {}

    /** This week is still open, so a run only ends once a whole week went by without a workout. */
    static Weeks weeks(List<LocalDate> sortedDays, LocalDate today) {
        List<LocalDate> best = List.of(), run = new ArrayList<>();
        for (LocalDate day : sortedDays) {
            LocalDate last = run.isEmpty() ? null : monday(run.getLast());
            if (monday(day).equals(last)) continue;
            if (last != null && !monday(day).equals(last.plusWeeks(1))) run = new ArrayList<>();
            run.add(day);
            if (run.size() > best.size()) best = List.copyOf(run);
        }
        boolean going = !run.isEmpty() && !monday(run.getLast()).isBefore(monday(today).minusWeeks(1));
        return new Weeks(going ? run.size() : 0, best);
    }

    private static LocalDate monday(LocalDate day) {
        return day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }
}
