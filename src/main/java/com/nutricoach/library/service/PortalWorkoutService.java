package com.nutricoach.library.service;

import com.nutricoach.library.dto.ClientScheduledWorkoutResponse;
import com.nutricoach.library.dto.ClientWorkoutLineResponse;
import com.nutricoach.library.dto.SectionExerciseResponse;
import com.nutricoach.library.dto.WorkoutResponse;
import com.nutricoach.common.exception.NutriCoachException;
import com.nutricoach.library.entity.ClientProgramAssignment;
import com.nutricoach.library.entity.ClientWorkoutAssignment;
import com.nutricoach.library.entity.ClientWorkoutCompletion;
import com.nutricoach.library.entity.ClientWorkoutSchedule;
import com.nutricoach.library.entity.Program;
import com.nutricoach.library.entity.ProgramDay;
import com.nutricoach.library.repository.ClientProgramAssignmentRepository;
import com.nutricoach.library.repository.ClientWorkoutAssignmentRepository;
import com.nutricoach.library.repository.ClientWorkoutCompletionRepository;
import com.nutricoach.library.repository.ClientWorkoutScheduleRepository;
import com.nutricoach.library.repository.ProgramDayRepository;
import com.nutricoach.library.repository.ProgramRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Derives a client's upcoming workouts (date + exercise preview) live from
 * their active program assignments — no materialized schedule rows.
 */
@Service
@RequiredArgsConstructor
public class PortalWorkoutService {

    private final ClientProgramAssignmentRepository assignmentRepository;
    private final ProgramRepository programRepository;
    private final ProgramDayRepository programDayRepository;
    private final ClientWorkoutCompletionRepository completionRepository;
    private final ClientWorkoutScheduleRepository scheduleRepository;
    private final ClientWorkoutAssignmentRepository workoutAssignmentRepository;
    private final WorkoutService workoutService;

    /**
     * The (workoutId, date) pairs a client was expected to train on within
     * {@code [from, to]} inclusive — program-derived days plus ad-hoc schedules.
     *
     * <p>Shared with {@link #listUpcoming}, which is the same expansion bounded
     * to today onward and enriched with exercise lines. Keeping one expansion
     * means the Training card and the client's own list can never disagree
     * about what was planned.
     */
    @Transactional(readOnly = true)
    public Set<PlannedWorkout> plannedBetween(UUID clientId, UUID coachId, LocalDate from, LocalDate to) {
        Set<PlannedWorkout> planned = new HashSet<>();

        for (ClientProgramAssignment a : assignmentRepository
                .findByCoachIdAndClientIdAndDeletedAtIsNullOrderByAssignedAtDesc(coachId, clientId)) {
            Program program = programRepository
                    .findByIdAndCoachIdAndDeletedAtIsNull(a.getProgramId(), coachId).orElse(null);
            if (program == null) continue;

            LocalDate startDate = a.getStartDate() != null
                    ? a.getStartDate()
                    : a.getAssignedAt().atZone(ZoneId.systemDefault()).toLocalDate();

            for (ProgramDay day : programDayRepository.findByProgramIdOrderByDayNumberAsc(program.getId())) {
                if (day.getWorkoutId() == null) continue;
                LocalDate date = startDate.plusDays(day.getDayNumber() - 1L);
                if (date.isBefore(from) || date.isAfter(to)) continue;
                planned.add(new PlannedWorkout(day.getWorkoutId(), date));
            }
        }

        for (ClientWorkoutSchedule sched : scheduleRepository
                .findByCoachIdAndClientIdAndScheduledDateBetweenAndDeletedAtIsNullOrderByScheduledDateAsc(
                        coachId, clientId, from, to)) {
            planned.add(new PlannedWorkout(sched.getWorkoutId(), sched.getScheduledDate()));
        }

        return planned;
    }

    /** One workout the client was expected to do on one date. */
    public record PlannedWorkout(UUID workoutId, LocalDate date) {}

    @Transactional(readOnly = true)
    public List<ClientScheduledWorkoutResponse> listUpcoming(UUID clientId, UUID coachId) {
        LocalDate today = LocalDate.now(ZoneId.systemDefault());
        List<ClientScheduledWorkoutResponse> out = new ArrayList<>();
        // Cache derived exercise lines per distinct workout to avoid re-fetching.
        Map<UUID, WorkoutResponse> workoutCache = new HashMap<>();

        Set<String> completedKeys = completedKeys(clientId, coachId);

        List<ClientProgramAssignment> assignments = assignmentRepository
                .findByCoachIdAndClientIdAndDeletedAtIsNullOrderByAssignedAtDesc(coachId, clientId);

        for (ClientProgramAssignment a : assignments) {
            Program program = programRepository
                    .findByIdAndCoachIdAndDeletedAtIsNull(a.getProgramId(), coachId)
                    .orElse(null);
            if (program == null) continue;

            LocalDate startDate = a.getStartDate() != null
                    ? a.getStartDate()
                    : a.getAssignedAt().atZone(ZoneId.systemDefault()).toLocalDate();

            for (ProgramDay day : programDayRepository.findByProgramIdOrderByDayNumberAsc(program.getId())) {
                if (day.getWorkoutId() == null) continue;
                LocalDate date = startDate.plusDays(day.getDayNumber() - 1L);
                if (date.isBefore(today)) continue;

                WorkoutResponse workout = workoutCache.computeIfAbsent(
                        day.getWorkoutId(), id -> loadWorkout(id, coachId));
                if (workout == null) continue; // workout deleted but still referenced

                out.add(toResponse(date, program, workout, null, completedKeys));
            }
        }

        // One-off workouts the coach put on a date. Skipped when a program already has the same one that day.
        Set<String> listed = new HashSet<>();
        out.forEach(w -> listed.add(completionKey(w.workoutId(), w.date())));
        for (ClientWorkoutSchedule sched : scheduleRepository
                .findByCoachIdAndClientIdAndScheduledDateGreaterThanEqualAndDeletedAtIsNull(
                        coachId, clientId, today)) {
            WorkoutResponse workout = workoutCache.computeIfAbsent(
                    sched.getWorkoutId(), id -> loadWorkout(id, coachId));
            if (workout == null || !listed.add(completionKey(workout.id(), sched.getScheduledDate()))) continue;
            out.add(toResponse(sched.getScheduledDate(), null, workout, sched.getNotes(), completedKeys));
        }

        out.sort(Comparator.comparing(ClientScheduledWorkoutResponse::date));
        return out;
    }

    /**
     * Workouts the coach assigned without a date. They stay available until the
     * coach removes them, so each is dated today and is done again tomorrow.
     * One that is already on today's schedule is left out.
     */
    @Transactional(readOnly = true)
    public List<ClientScheduledWorkoutResponse> listAnytime(UUID clientId, UUID coachId) {
        List<ClientWorkoutAssignment> assigned = workoutAssignmentRepository
                .findByCoachIdAndClientIdAndDeletedAtIsNullOrderByAssignedAtDesc(coachId, clientId);
        if (assigned.isEmpty()) return List.of();

        LocalDate today = LocalDate.now(ZoneId.systemDefault());
        Set<PlannedWorkout> plannedToday = plannedBetween(clientId, coachId, today, today);
        Set<String> completedKeys = completedKeys(clientId, coachId);
        List<ClientScheduledWorkoutResponse> out = new ArrayList<>();
        for (ClientWorkoutAssignment a : assigned) {
            if (plannedToday.contains(new PlannedWorkout(a.getWorkoutId(), today))) continue;
            WorkoutResponse workout = loadWorkout(a.getWorkoutId(), coachId);
            if (workout == null) continue; // workout deleted but still referenced
            out.add(toResponse(today, null, workout, a.getNotes(), completedKeys));
        }
        return out;
    }

    /**
     * Marks one of the client's derived upcoming/today workouts as completed.
     * Idempotent: completing an already-completed (client, workout, date) is a
     * no-op that returns success. Rejects a (workoutId, date) that does not match
     * a currently-scheduled or anytime workout so clients cannot write junk rows.
     */
    @Transactional
    public ClientScheduledWorkoutResponse complete(UUID clientId, UUID coachId, UUID workoutId, LocalDate date) {
        ClientScheduledWorkoutResponse match = Stream
                .concat(listUpcoming(clientId, coachId).stream(), listAnytime(clientId, coachId).stream())
                .filter(w -> w.workoutId().equals(workoutId) && w.date().equals(date))
                .findFirst()
                .orElseThrow(() -> NutriCoachException.notFound(
                        "No scheduled workout found for that workout and date"));

        // Idempotent via find-first: only insert when no active completion exists.
        completionRepository
                .findByCoachIdAndClientIdAndWorkoutIdAndWorkoutDateAndDeletedAtIsNull(
                        coachId, clientId, workoutId, date)
                .orElseGet(() -> completionRepository.save(ClientWorkoutCompletion.builder()
                        .coachId(coachId).clientId(clientId).workoutId(workoutId)
                        .workoutDate(date).completedAt(Instant.now()).build()));

        return new ClientScheduledWorkoutResponse(
                match.date(), match.programId(), match.programName(),
                match.workoutId(), match.workoutName(), match.exerciseCount(),
                match.exercises(), true, match.notes());
    }

    /** {@code program} is null for a one-off workout. */
    private ClientScheduledWorkoutResponse toResponse(
            LocalDate date, Program program, WorkoutResponse workout, String notes, Set<String> completedKeys) {
        List<ClientWorkoutLineResponse> lines = new ArrayList<>();
        if (workout.sections() != null) {
            workout.sections().forEach(s -> {
                if (s.exercises() != null) {
                    s.exercises().forEach(ex -> lines.add(
                            new ClientWorkoutLineResponse(ex.exerciseName(), ex.sets(), buildTarget(ex))));
                }
            });
        }
        return new ClientScheduledWorkoutResponse(
                date, program != null ? program.getId() : null, program != null ? program.getName() : null,
                workout.id(), workout.name(), lines.size(), lines,
                completedKeys.contains(completionKey(workout.id(), date)), notes);
    }

    /** All of this client's completions in one query (no N+1), keyed by workout and date. */
    private Set<String> completedKeys(UUID clientId, UUID coachId) {
        Set<String> keys = new HashSet<>();
        for (ClientWorkoutCompletion c : completionRepository
                .findByCoachIdAndClientIdAndDeletedAtIsNull(coachId, clientId)) {
            keys.add(completionKey(c.getWorkoutId(), c.getWorkoutDate()));
        }
        return keys;
    }

    private static String completionKey(UUID workoutId, LocalDate date) {
        return workoutId + "|" + date;
    }

    private WorkoutResponse loadWorkout(UUID workoutId, UUID coachId) {
        try {
            return workoutService.get(workoutId, coachId);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private String buildTarget(SectionExerciseResponse ex) {
        if (ex.weight() != null && !ex.weight().isBlank() && ex.reps() != null) {
            return ex.weight() + " x " + ex.reps();
        }
        if (ex.reps() != null) return ex.reps() + " reps";
        if (ex.durationSeconds() != null) return ex.durationSeconds() + "s";
        return "—";
    }
}
