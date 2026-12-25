package com.nutricoach.library.service;

import com.nutricoach.client.repository.ClientRepository;
import com.nutricoach.common.exception.NutriCoachException;
import com.nutricoach.library.dto.ExerciseMaxResponse;
import com.nutricoach.library.dto.SectionExerciseResponse;
import com.nutricoach.library.dto.WorkoutResponse;
import com.nutricoach.library.entity.ClientExerciseMax;
import com.nutricoach.library.entity.ClientWorkoutSet;
import com.nutricoach.library.entity.Exercise;
import com.nutricoach.library.repository.ClientExerciseMaxRepository;
import com.nutricoach.library.repository.ClientWorkoutSetRepository;
import com.nutricoach.library.repository.ExerciseRepository;
import com.nutricoach.library.service.StrengthTargets.Max;
import com.nutricoach.library.service.StrengthTargets.Target;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/** What each client can lift once, and the weights that follow from it. */
@Service
@RequiredArgsConstructor
public class ExerciseMaxService {

    private final ClientExerciseMaxRepository maxRepository;
    private final ClientWorkoutSetRepository setRepository;
    private final ExerciseRepository exerciseRepository;
    private final ClientRepository clientRepository;

    /** Every exercise we know a max for, by name. */
    @Transactional(readOnly = true)
    public List<ExerciseMaxResponse> list(UUID clientId, UUID coachId) {
        requireClient(clientId, coachId);
        Map<UUID, ClientExerciseMax> typed = typed(clientId, coachId);
        LocalDate tomorrow = LocalDate.now().plusDays(1);
        Map<UUID, List<ClientWorkoutSet>> sets = StrengthTargets.byExercise(setRepository
                .findByCoachIdAndClientIdAndPerformedOnBetween(coachId, clientId, tomorrow.minusDays(StrengthTargets.DAYS_BACK), tomorrow));
        Set<UUID> ids = new HashSet<>(typed.keySet());
        ids.addAll(sets.keySet());
        Map<UUID, Exercise> exercises = exerciseRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(Exercise::getId, Function.identity()));
        return ids.stream().filter(exercises::containsKey).map(id -> {
            Max max = StrengthTargets.max(typed.get(id), sets.getOrDefault(id, List.of()));
            return max == null ? null : response(exercises.get(id), max);
        }).filter(Objects::nonNull)
                .sorted(Comparator.comparing(ExerciseMaxResponse::exerciseName, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    @Transactional
    public ExerciseMaxResponse set(UUID clientId, UUID coachId, UUID exerciseId, BigDecimal weightKg) {
        requireClient(clientId, coachId);
        Exercise exercise = exerciseRepository.findAvailableById(exerciseId, coachId)
                .orElseThrow(() -> NutriCoachException.notFound("Exercise not found"));
        ClientExerciseMax max = maxRepository
                .findByCoachIdAndClientIdAndExerciseIdAndDeletedAtIsNull(coachId, clientId, exerciseId)
                .orElseGet(() -> ClientExerciseMax.builder().coachId(coachId).clientId(clientId).exerciseId(exerciseId).build());
        max.setWeightKg(weightKg);
        max.setSetOn(LocalDate.now());
        maxRepository.save(max);
        return response(exercise, new Max(weightKg, false, max.getSetOn()));
    }

    /** Back to the estimate from logged sets. */
    @Transactional
    public void remove(UUID clientId, UUID coachId, UUID exerciseId) {
        requireClient(clientId, coachId);
        ClientExerciseMax max = maxRepository
                .findByCoachIdAndClientIdAndExerciseIdAndDeletedAtIsNull(coachId, clientId, exerciseId)
                .orElseThrow(() -> NutriCoachException.notFound("No max was typed in for this exercise"));
        max.setDeletedAt(Instant.now());
        maxRepository.save(max);
    }

    /** The client's own weight for each line that asks for one. Sets from the day itself are left out, so it holds still. */
    @Transactional(readOnly = true)
    public Map<UUID, Target> targets(UUID clientId, UUID coachId, WorkoutResponse workout, LocalDate date) {
        Set<UUID> ids = workout.sections().stream().flatMap(s -> s.exercises().stream())
                .filter(ExerciseMaxService::hasRule).map(SectionExerciseResponse::exerciseId).collect(Collectors.toSet());
        if (ids.isEmpty()) return Map.of();
        Map<UUID, ClientExerciseMax> typed = typed(clientId, coachId);
        Map<UUID, List<ClientWorkoutSet>> sets = StrengthTargets.byExercise(setRepository
                .findByCoachIdAndClientIdAndExerciseIdInAndPerformedOnBetween(coachId, clientId, ids,
                        date.minusDays(StrengthTargets.DAYS_BACK), date.minusDays(1)));
        Map<UUID, Target> out = new HashMap<>();
        workout.sections().forEach(s -> s.exercises().stream().filter(ExerciseMaxService::hasRule).forEach(line -> {
            List<ClientWorkoutSet> recent = sets.getOrDefault(line.exerciseId(), List.of());
            Target target = StrengthTargets.target(line, WorkoutTargets.setCount(s, line),
                    StrengthTargets.max(typed.get(line.exerciseId()), recent), recent);
            if (target != null) out.put(line.id(), target);
        }));
        return out;
    }

    private static boolean hasRule(SectionExerciseResponse line) {
        return line.percentOfMax() != null || line.increaseKg() != null;
    }

    private Map<UUID, ClientExerciseMax> typed(UUID clientId, UUID coachId) {
        return maxRepository.findByCoachIdAndClientIdAndDeletedAtIsNull(coachId, clientId).stream()
                .collect(Collectors.toMap(ClientExerciseMax::getExerciseId, Function.identity()));
    }

    private static ExerciseMaxResponse response(Exercise exercise, Max max) {
        return new ExerciseMaxResponse(exercise.getId(), exercise.getName(), max.kg(), max.estimated(), max.date());
    }

    private void requireClient(UUID clientId, UUID coachId) {
        clientRepository.findByIdAndCoachIdAndDeletedAtIsNull(clientId, coachId)
                .orElseThrow(() -> NutriCoachException.notFound("Client not found"));
    }
}
