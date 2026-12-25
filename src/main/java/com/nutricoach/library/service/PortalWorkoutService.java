package com.nutricoach.library.service;

import com.nutricoach.common.exception.NutriCoachException;
import com.nutricoach.library.dto.ClientScheduledWorkoutResponse;
import com.nutricoach.library.dto.ClientWorkoutLineResponse;
import com.nutricoach.library.dto.CompleteWorkoutRequest;
import com.nutricoach.library.dto.CompletedWorkoutResponse;
import com.nutricoach.library.dto.LogSetRequest;
import com.nutricoach.library.dto.LoggedSetResponse;
import com.nutricoach.library.dto.SectionExerciseResponse;
import com.nutricoach.library.dto.WorkoutResponse;
import com.nutricoach.library.dto.WorkoutSessionResponse;
import com.nutricoach.library.dto.WorkoutSessionResponse.SessionExercise;
import com.nutricoach.library.dto.WorkoutSessionResponse.SessionSection;
import com.nutricoach.library.dto.WorkoutSessionResponse.SwapOption;
import com.nutricoach.library.dto.WorkoutsDoneResponse;
import com.nutricoach.library.dto.WorkoutsDoneResponse.Missed;
import com.nutricoach.library.entity.ClientProgramAssignment;
import com.nutricoach.library.entity.ClientWorkoutAssignment;
import com.nutricoach.library.entity.ClientWorkoutCompletion;
import com.nutricoach.library.entity.ClientWorkoutSchedule;
import com.nutricoach.library.entity.Exercise;
import com.nutricoach.library.entity.Program;
import com.nutricoach.library.entity.ProgramDay;
import com.nutricoach.library.repository.ClientProgramAssignmentRepository;
import com.nutricoach.library.repository.ClientWorkoutAssignmentRepository;
import com.nutricoach.library.repository.ClientWorkoutCompletionRepository;
import com.nutricoach.library.repository.ClientWorkoutScheduleRepository;
import com.nutricoach.library.repository.ExerciseRepository;
import com.nutricoach.library.repository.ProgramDayRepository;
import com.nutricoach.library.repository.ProgramRepository;
import com.nutricoach.library.service.StrengthTargets.Target;
import com.nutricoach.library.service.WorkoutLogService.LastTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Derives a client's workouts (date + exercise preview) live from
 * their active program assignments — no materialized schedule rows.
 */
@Service
@RequiredArgsConstructor
public class PortalWorkoutService {

    /** How long a workout the client did not get to stays open. */
    static final int MISSED_DAYS = 7;

    private final ClientProgramAssignmentRepository assignmentRepository;
    private final ProgramRepository programRepository;
    private final ProgramDayRepository programDayRepository;
    private final ClientWorkoutCompletionRepository completionRepository;
    private final ClientWorkoutScheduleRepository scheduleRepository;
    private final ClientWorkoutAssignmentRepository workoutAssignmentRepository;
    private final ExerciseRepository exerciseRepository;
    private final WorkoutService workoutService;
    private final WorkoutLogService workoutLogService;
    private final ExerciseMaxService exerciseMaxService;

    /** One workout the client was expected to do on one date. */
    public record PlannedWorkout(UUID workoutId, LocalDate date) {}

    /** A planned workout with where it came from. {@code program} is null for a one-off or anytime workout. */
    private record Slot(LocalDate date, Program program, UUID workoutId, String notes) {}

    /**
     * The (workoutId, date) pairs a client was expected to train on within
     * {@code [from, to]} inclusive — program-derived days plus ad-hoc schedules.
     *
     * <p>Same expansion as the client's own lists, so the Training card and those
     * lists can never disagree about what was planned.
     */
    @Transactional(readOnly = true)
    public Set<PlannedWorkout> plannedBetween(UUID clientId, UUID coachId, LocalDate from, LocalDate to) {
        return slots(clientId, coachId, from, to).stream()
                .map(s -> new PlannedWorkout(s.workoutId(), s.date())).collect(Collectors.toSet());
    }

    @Transactional(readOnly = true)
    public List<ClientScheduledWorkoutResponse> listUpcoming(UUID clientId, UUID coachId) {
        return describe(slots(clientId, coachId, today(), null), clientId, coachId);
    }

    /** Today's dated workouts, done or not. */
    @Transactional(readOnly = true)
    public List<ClientScheduledWorkoutResponse> listToday(UUID clientId, UUID coachId) {
        return describe(slots(clientId, coachId, today(), today()), clientId, coachId);
    }

    /** Dated workouts from the last week the client has not done, most recent first. */
    @Transactional(readOnly = true)
    public List<ClientScheduledWorkoutResponse> listMissed(UUID clientId, UUID coachId) {
        LocalDate today = today();
        return describe(slots(clientId, coachId, today.minusDays(MISSED_DAYS), today.minusDays(1)), clientId, coachId)
                .stream().filter(w -> !w.completed())
                .sorted(Comparator.comparing(ClientScheduledWorkoutResponse::date).reversed()).toList();
    }

    /** What the client got done of what was planned, both dates included. One for today that is still open is not missed yet. */
    @Transactional(readOnly = true)
    public WorkoutsDoneResponse doneBetween(UUID clientId, UUID coachId, LocalDate from, LocalDate to) {
        LocalDate today = today();
        List<ClientScheduledWorkoutResponse> planned = describe(slots(clientId, coachId, from, to), clientId, coachId)
                .stream().filter(w -> w.completed() || w.date().isBefore(today)).toList();
        List<Missed> missed = planned.stream().filter(w -> !w.completed())
                .map(w -> new Missed(w.workoutName(), w.date())).toList();
        Set<PlannedWorkout> listed = planned.stream()
                .map(w -> new PlannedWorkout(w.workoutId(), w.date())).collect(Collectors.toSet());
        long extra = completionRepository.findByCoachIdAndClientIdAndDeletedAtIsNull(coachId, clientId).stream()
                .filter(c -> !c.getWorkoutDate().isBefore(from) && !c.getWorkoutDate().isAfter(to))
                .filter(c -> !listed.contains(new PlannedWorkout(c.getWorkoutId(), c.getWorkoutDate()))).count();
        return new WorkoutsDoneResponse(planned.size(), planned.size() - missed.size(), (int) extra, missed);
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

        LocalDate today = today();
        Set<PlannedWorkout> plannedToday = plannedBetween(clientId, coachId, today, today);
        return describe(assigned.stream()
                .filter(a -> !plannedToday.contains(new PlannedWorkout(a.getWorkoutId(), today)))
                .map(a -> new Slot(today, null, a.getWorkoutId(), a.getNotes())).toList(), clientId, coachId);
    }

    /** One workout in full, for doing it: exercises, targets, what is logged so far, and last time's numbers. */
    @Transactional(readOnly = true)
    public WorkoutSessionResponse session(UUID clientId, UUID coachId, UUID workoutId, LocalDate date) {
        Optional<ClientWorkoutCompletion> completion = completion(clientId, coachId, workoutId, date);
        Slot slot = requireSlot(clientId, coachId, workoutId, date, completion.isPresent());
        WorkoutResponse workout = requireWorkout(workoutId, coachId);

        Map<UUID, List<LoggedSetResponse>> logged = completion.map(workoutLogService::loggedByLine).orElse(Map.of());
        List<SectionExerciseResponse> lines = workout.sections().stream().flatMap(s -> s.exercises().stream()).toList();
        Set<UUID> planned = lines.stream().map(SectionExerciseResponse::exerciseId).collect(Collectors.toSet());
        Set<UUID> known = new HashSet<>(planned);
        logged.values().forEach(sets -> sets.forEach(s -> known.add(s.exerciseId())));
        Map<UUID, Exercise> exercises = exerciseRepository.findAllById(known).stream()
                .collect(Collectors.toMap(Exercise::getId, Function.identity()));
        Map<UUID, List<Exercise>> swaps = swaps(lines, logged, exercises, planned, coachId);
        swaps.values().forEach(options -> options.forEach(e -> known.add(e.getId())));
        Map<UUID, LastTime> lastTime = workoutLogService.lastTime(clientId, coachId, known, date);

        Map<UUID, Target> targets = exerciseMaxService.targets(clientId, coachId, workout, date);

        List<SessionSection> sections = workout.sections().stream().map(s -> new SessionSection(
                s.name(), s.format(), WorkoutTargets.formatLabel(s), s.rounds(), s.durationSeconds(), s.description(),
                s.exercises().stream().map(line -> {
                    Exercise ex = exercises.get(line.exerciseId());
                    LastTime last = lastTime.get(line.exerciseId());
                    Target target = targets.get(line.id());
                    BigDecimal kg = target == null ? null : target.kg();
                    return new SessionExercise(line.id(), line.exerciseId(), line.exerciseName(),
                            ex == null ? null : ex.getVideoUrl(), ex == null ? null : instructions(ex), line.notes(),
                            WorkoutTargets.setCount(s, line), WorkoutTargets.of(line, kg),
                            line.reps(), line.durationSeconds(),
                            kg == null ? line.weight() : StrengthTargets.text(kg) + "kg",
                            target == null ? null : target.why(), line.percentOfMax(), line.restSeconds(),
                            line.tempo(), line.rpe(),
                            logged.getOrDefault(line.id(), List.of()),
                            last == null ? null : last.date(), last == null ? List.of() : last.sets(),
                            swaps.get(line.id()).stream().map(e -> toSwapOption(e, line, lastTime.get(e.getId()))).toList());
                }).toList())).toList();

        return new WorkoutSessionResponse(workout.id(), workout.name(), workout.description(),
                slot.program() == null ? null : slot.program().getName(), date, slot.notes(),
                completion.isPresent(), completion.map(ClientWorkoutCompletion::getRating).orElse(null),
                completion.map(ClientWorkoutCompletion::getClientNote).orElse(null), sections);
    }

    /** For each line, what can be done instead. Anything the client already swapped in stays on the list. */
    private Map<UUID, List<Exercise>> swaps(List<SectionExerciseResponse> lines, Map<UUID, List<LoggedSetResponse>> logged,
                                            Map<UUID, Exercise> exercises, Set<UUID> planned, UUID coachId) {
        List<Exercise> available = exerciseRepository.findAvailableTo(coachId);
        return lines.stream().collect(Collectors.toMap(SectionExerciseResponse::id, line -> {
            Exercise exercise = exercises.get(line.exerciseId());
            Stream<Exercise> done = logged.getOrDefault(line.id(), List.of()).stream()
                    .map(LoggedSetResponse::exerciseId).filter(id -> !id.equals(line.exerciseId())).map(exercises::get);
            Stream<Exercise> similar = exercise == null ? Stream.of()
                    : ExerciseSwaps.forExercise(exercise, available, planned).stream();
            return Stream.concat(done, similar).filter(Objects::nonNull)
                    .collect(Collectors.toMap(Exercise::getId, Function.identity(), (a, b) -> a, LinkedHashMap::new))
                    .values().stream().toList();
        }));
    }

    private static SwapOption toSwapOption(Exercise ex, SectionExerciseResponse line, LastTime last) {
        return new SwapOption(ex.getId(), ex.getName(), ex.getEquipment(), ex.getVideoUrl(), instructions(ex),
                WorkoutTargets.withoutWeight(line),
                last == null ? null : last.date(), last == null ? List.of() : last.sets());
    }

    /**
     * Marks a workout done and saves the sets sent with it, if any. Sending it again
     * is safe: it replaces the sets and never adds a second completion. Rejects a
     * (workoutId, date) the client was not given so they cannot write junk rows.
     */
    @Transactional
    public CompletedWorkoutResponse complete(UUID clientId, UUID coachId, CompleteWorkoutRequest req) {
        UUID workoutId = req.workoutId();
        LocalDate date = req.date();
        Optional<ClientWorkoutCompletion> existing = completion(clientId, coachId, workoutId, date);
        requireSlot(clientId, coachId, workoutId, date, existing.isPresent());
        WorkoutResponse workout = requireWorkout(workoutId, coachId);

        ClientWorkoutCompletion completion = existing.orElseGet(() -> completionRepository.saveAndFlush(
                ClientWorkoutCompletion.builder()
                        .coachId(coachId).clientId(clientId).workoutId(workoutId)
                        .workoutDate(date).completedAt(Instant.now()).build()));
        if (req.rating() != null) completion.setRating(req.rating());
        if (req.note() != null) completion.setClientNote(StringUtils.hasText(req.note()) ? req.note().strip() : null);
        List<String> bests = req.sets() == null ? List.of() : workoutLogService.replaceSets(completion, workout, req.sets());

        return new CompletedWorkoutResponse(workout.id(), workout.name(), date, true, bests);
    }

    // ── What is planned ───────────────────────────────────────────────────────

    /** Every dated workout from {@code from} to {@code to} inclusive, oldest first. A null {@code to} means no end. */
    private List<Slot> slots(UUID clientId, UUID coachId, LocalDate from, LocalDate to) {
        List<Slot> out = new ArrayList<>();
        for (ClientProgramAssignment a : assignmentRepository
                .findByCoachIdAndClientIdAndDeletedAtIsNullOrderByAssignedAtDesc(coachId, clientId)) {
            Program program = programRepository
                    .findByIdAndCoachIdAndDeletedAtIsNull(a.getProgramId(), coachId).orElse(null);
            if (program == null) continue;

            LocalDate startDate = startDate(a);
            for (ProgramDay day : programDayRepository.findByProgramIdOrderByDayNumberAsc(program.getId())) {
                if (day.getWorkoutId() == null) continue;
                LocalDate date = startDate.plusDays(day.getDayNumber() - 1L);
                if (date.isBefore(from) || (to != null && date.isAfter(to))) continue;
                out.add(new Slot(date, program, day.getWorkoutId(), null));
            }
        }

        // One-off workouts the coach put on a date. Skipped when a program already has the same one that day.
        Set<PlannedWorkout> listed = new HashSet<>();
        out.forEach(s -> listed.add(new PlannedWorkout(s.workoutId(), s.date())));
        List<ClientWorkoutSchedule> schedules = to == null
                ? scheduleRepository.findByCoachIdAndClientIdAndScheduledDateGreaterThanEqualAndDeletedAtIsNull(
                        coachId, clientId, from)
                : scheduleRepository.findByCoachIdAndClientIdAndScheduledDateBetweenAndDeletedAtIsNullOrderByScheduledDateAsc(
                        coachId, clientId, from, to);
        for (ClientWorkoutSchedule s : schedules) {
            if (listed.add(new PlannedWorkout(s.getWorkoutId(), s.getScheduledDate()))) {
                out.add(new Slot(s.getScheduledDate(), null, s.getWorkoutId(), s.getNotes()));
            }
        }
        out.sort(Comparator.comparing(Slot::date));
        return out;
    }

    /** The day a program's day 1 falls on for this client. */
    static LocalDate startDate(ClientProgramAssignment a) {
        return a.getStartDate() != null ? a.getStartDate()
                : a.getAssignedAt().atZone(ZoneId.systemDefault()).toLocalDate();
    }

    /**
     * Finds the client's workout on a date, or 404s. Anything they already did stays
     * open however old it is, so a log can be looked up and corrected.
     */
    private Slot requireSlot(UUID clientId, UUID coachId, UUID workoutId, LocalDate date, boolean done) {
        LocalDate today = today();
        if (done || !date.isBefore(today.minusDays(MISSED_DAYS))) {
            Stream<Slot> dated = slots(clientId, coachId, date, date).stream();
            // Past days too: one finished without internet arrives when the phone is next online.
            Stream<Slot> anytime = date.isAfter(today) ? Stream.of() : workoutAssignmentRepository
                    .findByClientIdAndWorkoutIdAndDeletedAtIsNull(clientId, workoutId).stream()
                    .filter(a -> a.getCoachId().equals(coachId))
                    .map(a -> new Slot(date, null, workoutId, a.getNotes()));
            Optional<Slot> found = Stream.concat(dated, anytime).filter(s -> s.workoutId().equals(workoutId)).findFirst();
            if (found.isPresent()) return found.get();
        }
        if (done) return new Slot(date, null, workoutId, null);
        throw NutriCoachException.notFound("No scheduled workout found for that workout and date");
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private List<ClientScheduledWorkoutResponse> describe(List<Slot> slots, UUID clientId, UUID coachId) {
        if (slots.isEmpty()) return List.of();
        // One query for all completions, and each workout loaded once however often it repeats.
        Set<PlannedWorkout> done = completionRepository.findByCoachIdAndClientIdAndDeletedAtIsNull(coachId, clientId).stream()
                .map(c -> new PlannedWorkout(c.getWorkoutId(), c.getWorkoutDate())).collect(Collectors.toSet());
        Map<UUID, Optional<WorkoutResponse>> workouts = new HashMap<>();
        return slots.stream()
                .flatMap(s -> workouts.computeIfAbsent(s.workoutId(), id -> loadWorkout(id, coachId)).stream()
                        .map(w -> toResponse(s, w, done.contains(new PlannedWorkout(w.id(), s.date())))))
                .toList();
    }

    private static ClientScheduledWorkoutResponse toResponse(Slot slot, WorkoutResponse workout, boolean completed) {
        List<ClientWorkoutLineResponse> lines = workout.sections().stream()
                .flatMap(s -> s.exercises().stream().map(ex -> new ClientWorkoutLineResponse(
                        ex.exerciseName(), WorkoutTargets.plannedSets(s, ex), WorkoutTargets.of(ex))))
                .toList();
        return new ClientScheduledWorkoutResponse(slot.date(),
                slot.program() == null ? null : slot.program().getId(),
                slot.program() == null ? null : slot.program().getName(),
                workout.id(), workout.name(), lines.size(), lines, completed, slot.notes());
    }

    /** The two text fields a coach can fill on an exercise, as one. */
    private static String instructions(Exercise ex) {
        String text = Stream.of(ex.getDescription(), ex.getNotes()).filter(StringUtils::hasText)
                .map(String::trim).distinct().collect(Collectors.joining("\n\n"));
        return text.isEmpty() ? null : text;
    }

    private Optional<ClientWorkoutCompletion> completion(UUID clientId, UUID coachId, UUID workoutId, LocalDate date) {
        return completionRepository.findByCoachIdAndClientIdAndWorkoutIdAndWorkoutDateAndDeletedAtIsNull(
                coachId, clientId, workoutId, date);
    }

    /** Empty when the coach has deleted a workout that is still referenced. */
    private Optional<WorkoutResponse> loadWorkout(UUID workoutId, UUID coachId) {
        return workoutService.find(workoutId, coachId);
    }

    private WorkoutResponse requireWorkout(UUID workoutId, UUID coachId) {
        return loadWorkout(workoutId, coachId).orElseThrow(() ->
                NutriCoachException.notFound("No scheduled workout found for that workout and date"));
    }

    private static LocalDate today() {
        return LocalDate.now(ZoneId.systemDefault());
    }
}
