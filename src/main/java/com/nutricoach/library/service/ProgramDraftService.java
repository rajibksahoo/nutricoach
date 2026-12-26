package com.nutricoach.library.service;

import com.nutricoach.common.exception.NutriCoachException;
import com.nutricoach.library.dto.CreateProgramRequest;
import com.nutricoach.library.dto.ProgramDraft;
import com.nutricoach.library.entity.*;
import com.nutricoach.library.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Turns a corrected draft into a program with its workouts, all of it or nothing. */
@Service
@RequiredArgsConstructor
public class ProgramDraftService {

    private final ProgramService programService;
    private final ProgramDayRepository dayRepository;
    private final WorkoutRepository workoutRepository;
    private final WorkoutSectionRepository sectionRepository;
    private final WorkoutSectionAssignmentRepository assignmentRepository;
    private final WorkoutSectionExerciseRepository lineRepository;
    private final ExerciseRepository exerciseRepository;

    @Transactional
    public UUID save(UUID coachId, ProgramDraft draft) {
        checkDays(draft);
        Exercises exercises = new Exercises(coachId, exerciseRepository.findAvailableTo(coachId));
        // New exercises before any workout: order_inserts writes table by table, in the order each was first used.
        draft.workouts().forEach(w -> w.sections().forEach(s -> s.exercises().forEach(exercises::idFor)));
        List<UUID> workouts = draft.workouts().stream().map(w -> saveWorkout(coachId, w, exercises)).toList();
        UUID programId = programService.create(coachId, new CreateProgramRequest(draft.name().strip(), draft.description(),
                draft.weeks(), null, draft.modality(), draft.experienceLevel(), null)).id();
        dayRepository.saveAll(draft.days().stream().map(d -> ProgramDay.builder()
                .programId(programId).dayNumber(d.dayNumber()).workoutId(workouts.get(d.workout())).build()).toList());
        return programId;
    }

    private static void checkDays(ProgramDraft draft) {
        Set<Integer> taken = new HashSet<>();
        for (ProgramDraft.DraftDay day : draft.days()) {
            if (day.dayNumber() > draft.weeks() * 7 || day.workout() >= draft.workouts().size() || !taken.add(day.dayNumber())) {
                throw NutriCoachException.badRequest("Each day needs one workout from this program, inside its weeks");
            }
        }
    }

    private UUID saveWorkout(UUID coachId, ProgramDraft.DraftWorkout draft, Exercises exercises) {
        UUID workoutId = workoutRepository.save(Workout.builder().coachId(coachId).name(draft.name().strip()).build()).getId();
        int position = 0;
        for (ProgramDraft.DraftSection s : draft.sections()) {
            UUID sectionId = sectionRepository.save(WorkoutSection.builder().coachId(coachId)
                    .name(s.name().strip()).sectionType(s.type()).format(s.format())
                    .rounds(s.rounds()).durationSeconds(s.durationSeconds()).build()).getId();
            assignmentRepository.save(WorkoutSectionAssignment.builder()
                    .workoutId(workoutId).sectionId(sectionId).position(position++).build());
            int line = 0;
            for (ProgramDraft.DraftExercise l : s.exercises()) lineRepository.save(toLine(sectionId, line++, l, exercises));
        }
        return workoutId;
    }

    private static WorkoutSectionExercise toLine(UUID sectionId, int position, ProgramDraft.DraftExercise l, Exercises exercises) {
        boolean share = l.percentOfMax() != null;
        if (share && l.increaseKg() != null) {
            throw NutriCoachException.badRequest("Choose a percent of max or an increase, not both");
        }
        return WorkoutSectionExercise.builder().sectionId(sectionId).position(position).exerciseId(exercises.idFor(l))
                .sets(l.sets()).reps(l.reps()).durationSeconds(l.durationSeconds()).restSeconds(l.restSeconds())
                .weight(share ? null : l.weight()).percentOfMax(l.percentOfMax()).increaseKg(l.increaseKg())
                .tempo(l.tempo()).rpe(l.rpe()).notes(l.notes()).build();
    }

    /** The exercises this coach can use. A new one is added once, however often the program has it. */
    private class Exercises {
        private final UUID coachId;
        private final Map<UUID, Exercise> byId;
        private final Map<String, UUID> byName = new HashMap<>();

        Exercises(UUID coachId, List<Exercise> available) {
            this.coachId = coachId;
            this.byId = available.stream().collect(Collectors.toMap(Exercise::getId, Function.identity()));
            available.stream().sorted(Comparator.comparing((Exercise e) -> e.getCoachId() == null))
                    .forEach(e -> byName.putIfAbsent(key(e.getName()), e.getId()));
        }

        UUID idFor(ProgramDraft.DraftExercise line) {
            if (line.exerciseId() != null) {
                if (!byId.containsKey(line.exerciseId())) throw NutriCoachException.notFound("Exercise not found");
                return line.exerciseId();
            }
            if (!line.addAsNew()) throw NutriCoachException.badRequest("Choose an exercise for " + line.name());
            return byName.computeIfAbsent(key(line.name()), k -> exerciseRepository.save(Exercise.builder()
                    .coachId(coachId).name(line.name().strip()).category(Exercise.Category.strength).custom(true)
                    .build()).getId());
        }

        private static String key(String name) {
            return name.strip().toLowerCase(Locale.ROOT);
        }
    }
}
