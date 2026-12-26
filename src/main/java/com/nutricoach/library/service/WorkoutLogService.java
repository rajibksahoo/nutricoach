package com.nutricoach.library.service;

import com.nutricoach.client.repository.ClientRepository;
import com.nutricoach.common.exception.NutriCoachException;
import com.nutricoach.library.dto.ExerciseHistoryResponse;
import com.nutricoach.library.dto.LogSetRequest;
import com.nutricoach.library.dto.LoggedSetResponse;
import com.nutricoach.library.dto.PersonalBestResponse;
import com.nutricoach.library.dto.SectionExerciseResponse;
import com.nutricoach.library.dto.WorkoutLogResponse;
import com.nutricoach.library.dto.WorkoutLogResponse.LoggedExercise;
import com.nutricoach.library.dto.WorkoutResponse;
import com.nutricoach.library.entity.ClientWorkoutCompletion;
import com.nutricoach.library.entity.ClientWorkoutSet;
import com.nutricoach.library.entity.Exercise;
import com.nutricoach.library.entity.Workout;
import com.nutricoach.library.mapper.WorkoutLogMapper;
import com.nutricoach.library.repository.ClientWorkoutCompletionRepository;
import com.nutricoach.library.repository.ClientWorkoutSetRepository;
import com.nutricoach.library.repository.ExerciseRepository;
import com.nutricoach.library.repository.WorkoutRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** What clients actually did: the sets they log, their history per exercise, and their personal bests. */
@Service
@RequiredArgsConstructor
public class WorkoutLogService {

    /** Enough for months of one exercise without an unbounded read. */
    private static final int HISTORY_SETS = 300;

    /** Same order as the personal-best queries: heaviest, then most reps, then longest. */
    private static final Comparator<ClientWorkoutSet> BY_BEST = Comparator
            .comparing((ClientWorkoutSet s) -> s.getWeightKg() == null ? BigDecimal.ZERO : s.getWeightKg())
            .thenComparing(s -> s.getReps() == null ? 0 : s.getReps())
            .thenComparing(s -> s.getDurationSeconds() == null ? 0 : s.getDurationSeconds());

    private final ClientWorkoutSetRepository setRepository;
    private final ClientWorkoutCompletionRepository completionRepository;
    private final ExerciseRepository exerciseRepository;
    private final WorkoutRepository workoutRepository;
    private final ClientRepository clientRepository;
    private final WorkoutService workoutService;
    private final WorkoutLogMapper mapper;

    /**
     * Saves the sets of one finished workout, replacing any logged for it before.
     *
     * @return names of the exercises where the client beat their earlier best
     */
    @Transactional
    public List<String> replaceSets(ClientWorkoutCompletion completion, WorkoutResponse workout, List<LogSetRequest> sets) {
        UUID coachId = completion.getCoachId();
        Map<UUID, UUID> exerciseByLine = lines(workout).stream()
                .collect(Collectors.toMap(p -> p.exercise().id(), p -> p.exercise().exerciseId()));

        // Sets for a line the coach has removed since are kept: the client can no longer see or resend them.
        Set<UUID> replaced = new HashSet<>(exerciseByLine.keySet());
        sets.forEach(s -> replaced.add(s.sectionExerciseId()));
        if (!replaced.isEmpty()) setRepository.deleteLines(coachId, completion.getId(), replaced);

        Set<String> seen = new HashSet<>();
        Map<UUID, UUID> swappedIn = new HashMap<>();
        List<ClientWorkoutSet> rows = new ArrayList<>();
        for (LogSetRequest s : sets) {
            if (!seen.add(s.sectionExerciseId() + "|" + s.setNumber())) {
                throw NutriCoachException.badRequest("The same set was sent twice");
            }
            // Not the planned one after a swap, or when the coach edited the workout while the client was
            // training. It may even be deleted by now: a workout done offline can arrive days later.
            UUID exerciseId = s.exerciseId().equals(exerciseByLine.get(s.sectionExerciseId())) ? s.exerciseId()
                    : swappedIn.computeIfAbsent(s.exerciseId(), id -> exerciseRepository.findOnceAvailableById(id, coachId)
                            .orElseThrow(() -> NutriCoachException.badRequest("Unknown exercise")).getId());
            rows.add(ClientWorkoutSet.builder()
                    .coachId(coachId).clientId(completion.getClientId()).completionId(completion.getId())
                    .exerciseId(exerciseId).sectionExerciseId(s.sectionExerciseId())
                    .performedOn(completion.getWorkoutDate()).setNumber(s.setNumber())
                    .reps(s.reps()).weightKg(s.weightKg()).durationSeconds(s.durationSeconds()).rpe(s.rpe())
                    .build());
        }
        setRepository.saveAll(rows);
        return newBests(completion, rows);
    }

    /** A first-ever log is not reported: everything would be a record. */
    private List<String> newBests(ClientWorkoutCompletion completion, List<ClientWorkoutSet> rows) {
        Map<UUID, ClientWorkoutSet> today = rows.stream().collect(Collectors.toMap(
                ClientWorkoutSet::getExerciseId, Function.identity(), (a, b) -> BY_BEST.compare(a, b) >= 0 ? a : b,
                LinkedHashMap::new));
        if (today.isEmpty()) return List.of();

        List<UUID> beaten = setRepository.findBestsOutside(
                        completion.getCoachId(), completion.getClientId(), completion.getId(), today.keySet()).stream()
                .filter(before -> BY_BEST.compare(today.get(before.getExerciseId()), before) > 0)
                .map(ClientWorkoutSet::getExerciseId).toList();
        Map<UUID, String> names = exerciseNames(beaten);
        return today.keySet().stream().filter(beaten::contains).map(names::get).toList();
    }

    /** Sets logged for one workout, by line. */
    @Transactional(readOnly = true)
    public Map<UUID, List<LoggedSetResponse>> loggedByLine(ClientWorkoutCompletion completion) {
        return setRepository.findByCoachIdAndClientIdAndCompletionIdInOrderBySetNumberAsc(
                        completion.getCoachId(), completion.getClientId(), List.of(completion.getId())).stream()
                .collect(Collectors.groupingBy(ClientWorkoutSet::getSectionExerciseId,
                        Collectors.mapping(mapper::toLoggedSet, Collectors.toList())));
    }

    /** For each exercise, the last day it was done before {@code date} and the sets done then. */
    @Transactional(readOnly = true)
    public Map<UUID, LastTime> lastTime(UUID clientId, UUID coachId, Collection<UUID> exerciseIds, LocalDate date) {
        if (exerciseIds.isEmpty()) return Map.of();
        Map<UUID, List<ClientWorkoutSet>> byExercise = setRepository
                .findLastBefore(coachId, clientId, exerciseIds, date).stream()
                .collect(Collectors.groupingBy(ClientWorkoutSet::getExerciseId));
        return byExercise.entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey, e -> new LastTime(
                e.getValue().getFirst().getPerformedOn(), e.getValue().stream().map(mapper::toLoggedSet).toList())));
    }

    public record LastTime(LocalDate date, List<LoggedSetResponse> sets) {}

    @Transactional(readOnly = true)
    public ExerciseHistoryResponse history(UUID clientId, UUID coachId, UUID exerciseId) {
        requireClient(clientId, coachId);
        List<ClientWorkoutSet> sets = setRepository
                .findByCoachIdAndClientIdAndExerciseIdOrderByPerformedOnDescSetNumberAsc(
                        coachId, clientId, exerciseId, Limit.of(HISTORY_SETS));
        // A deleted exercise keeps its history, so only one that was never logged has to exist.
        String name = sets.isEmpty()
                ? exerciseRepository.findAvailableById(exerciseId, coachId).map(Exercise::getName)
                        .orElseThrow(() -> NutriCoachException.notFound("Exercise not found"))
                : exerciseNames(List.of(exerciseId)).get(exerciseId);

        Map<LocalDate, List<LoggedSetResponse>> byDay = sets.stream().collect(Collectors.groupingBy(
                ClientWorkoutSet::getPerformedOn, LinkedHashMap::new,
                Collectors.mapping(mapper::toLoggedSet, Collectors.toList())));
        return new ExerciseHistoryResponse(exerciseId, name,
                personalBests(clientId, coachId).stream()
                        .filter(b -> b.exerciseId().equals(exerciseId)).findFirst().orElse(null),
                byDay.entrySet().stream()
                        .map(e -> new ExerciseHistoryResponse.HistoryDay(e.getKey(), e.getValue())).toList());
    }

    @Transactional(readOnly = true)
    public List<PersonalBestResponse> personalBests(UUID clientId, UUID coachId) {
        requireClient(clientId, coachId);
        List<ClientWorkoutSet> bests = setRepository.findBests(coachId, clientId);
        Map<UUID, String> names = exerciseNames(bests.stream().map(ClientWorkoutSet::getExerciseId).toList());
        return bests.stream()
                .map(s -> mapper.toPersonalBest(s, names.get(s.getExerciseId())))
                .sorted(Comparator.comparing(PersonalBestResponse::exerciseName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /** The client's latest finished workouts, planned beside done. */
    @Transactional(readOnly = true)
    public List<WorkoutLogResponse> recentLog(UUID clientId, UUID coachId) {
        requireClient(clientId, coachId);
        List<ClientWorkoutCompletion> completions = completionRepository
                .findTop30ByCoachIdAndClientIdAndDeletedAtIsNullOrderByWorkoutDateDescCompletedAtDesc(coachId, clientId);
        if (completions.isEmpty()) return List.of();

        Map<UUID, List<ClientWorkoutSet>> setsByCompletion = setRepository
                .findByCoachIdAndClientIdAndCompletionIdInOrderBySetNumberAsc(coachId, clientId,
                        completions.stream().map(ClientWorkoutCompletion::getId).toList()).stream()
                .collect(Collectors.groupingBy(ClientWorkoutSet::getCompletionId));
        Map<UUID, String> exerciseNames = exerciseNames(setsByCompletion.values().stream()
                .flatMap(List::stream).map(ClientWorkoutSet::getExerciseId).distinct().toList());
        // By id, so a workout deleted since still shows its name.
        Map<UUID, Workout> workouts = workoutRepository
                .findAllById(completions.stream().map(ClientWorkoutCompletion::getWorkoutId).distinct().toList()).stream()
                .filter(w -> w.getCoachId().equals(coachId))
                .collect(Collectors.toMap(Workout::getId, Function.identity()));
        Map<UUID, List<PlannedLine>> plans = workouts.values().stream()
                .filter(w -> w.getDeletedAt() == null)
                .collect(Collectors.toMap(Workout::getId, w -> lines(workoutService.get(w.getId(), coachId))));

        return completions.stream().map(c -> new WorkoutLogResponse(
                c.getId(), c.getWorkoutId(),
                workouts.containsKey(c.getWorkoutId()) ? workouts.get(c.getWorkoutId()).getName() : "Workout",
                c.getWorkoutDate(), c.getCompletedAt(), c.getRating(), c.getClientNote(),
                loggedExercises(plans.getOrDefault(c.getWorkoutId(), List.of()),
                        setsByCompletion.getOrDefault(c.getId(), List.of()), exerciseNames))).toList();
    }

    /** In the order of the workout, including anything skipped, then lines the coach has removed since. */
    private List<LoggedExercise> loggedExercises(List<PlannedLine> plan, List<ClientWorkoutSet> sets,
                                                 Map<UUID, String> names) {
        if (sets.isEmpty()) return List.of();
        Map<UUID, List<ClientWorkoutSet>> byLine = sets.stream().collect(Collectors.groupingBy(
                ClientWorkoutSet::getSectionExerciseId, LinkedHashMap::new, Collectors.toList()));
        List<LoggedExercise> out = new ArrayList<>();
        for (PlannedLine planned : plan) {
            SectionExerciseResponse line = planned.exercise();
            Map<UUID, List<ClientWorkoutSet>> done = byExercise(byLine.remove(line.id()));
            List<ClientWorkoutSet> asPlanned = done.remove(line.exerciseId());
            // Swapped from the first set: the planned exercise was replaced, not skipped.
            boolean replaced = asPlanned == null && !done.isEmpty();
            if (!replaced) {
                out.add(new LoggedExercise(line.exerciseId(), line.exerciseName(), planned.sets(), WorkoutTargets.of(line),
                        toLoggedSets(asPlanned), null));
            }
            done.forEach((exerciseId, swapped) -> out.add(new LoggedExercise(exerciseId, names.get(exerciseId),
                    replaced ? planned.sets() : null, WorkoutTargets.withoutWeight(line),
                    toLoggedSets(swapped), line.exerciseName())));
        }
        byLine.values().forEach(line -> byExercise(line).forEach((exerciseId, done) -> out.add(new LoggedExercise(
                exerciseId, names.get(exerciseId), null, null, toLoggedSets(done), null))));
        return out;
    }

    private static Map<UUID, List<ClientWorkoutSet>> byExercise(List<ClientWorkoutSet> sets) {
        return sets == null ? new LinkedHashMap<>() : sets.stream().collect(Collectors.groupingBy(
                ClientWorkoutSet::getExerciseId, LinkedHashMap::new, Collectors.toList()));
    }

    private List<LoggedSetResponse> toLoggedSets(List<ClientWorkoutSet> sets) {
        return sets == null ? List.of() : sets.stream().map(mapper::toLoggedSet).toList();
    }

    private record PlannedLine(SectionExerciseResponse exercise, Integer sets) {}

    private static List<PlannedLine> lines(WorkoutResponse workout) {
        return workout.sections().stream().flatMap(s -> s.exercises().stream()
                .map(ex -> new PlannedLine(ex, WorkoutTargets.plannedSets(s, ex)))).toList();
    }

    /** Deleted exercises included: a log keeps the name it was done under. */
    private Map<UUID, String> exerciseNames(Collection<UUID> ids) {
        if (ids.isEmpty()) return Map.of();
        return exerciseRepository.findAllById(ids).stream().collect(Collectors.toMap(Exercise::getId, Exercise::getName));
    }

    private void requireClient(UUID clientId, UUID coachId) {
        clientRepository.findByIdAndCoachIdAndDeletedAtIsNull(clientId, coachId)
                .orElseThrow(() -> NutriCoachException.notFound("Client not found"));
    }
}
