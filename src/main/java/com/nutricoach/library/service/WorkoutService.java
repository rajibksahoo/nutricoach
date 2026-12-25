package com.nutricoach.library.service;

import com.nutricoach.common.exception.NutriCoachException;
import com.nutricoach.library.dto.*;
import com.nutricoach.library.entity.*;
import com.nutricoach.library.mapper.WorkoutMapper;
import com.nutricoach.library.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class WorkoutService {

    private final WorkoutRepository workoutRepository;
    private final WorkoutSectionRepository sectionRepository;
    private final WorkoutSectionExerciseRepository sectionExerciseRepository;
    private final WorkoutSectionAssignmentRepository assignmentRepository;
    private final ExerciseRepository exerciseRepository;
    private final WorkoutMapper workoutMapper;

    // ── Workouts ──────────────────────────────────────────────────────────────

    @Transactional
    public WorkoutSummaryResponse create(UUID coachId, CreateWorkoutRequest req) {
        Workout w = Workout.builder()
                .coachId(coachId)
                .name(req.name())
                .description(req.description())
                .estimatedDurationMinutes(req.estimatedDurationMinutes())
                .tags(req.tags())
                .build();
        return workoutMapper.toSummary(workoutRepository.save(w));
    }

    @Transactional(readOnly = true)
    public List<WorkoutSummaryResponse> list(UUID coachId) {
        return workoutRepository.findByCoachIdAndClientIdIsNullAndDeletedAtIsNullOrderByNameAsc(coachId)
                .stream().map(workoutMapper::toSummary).toList();
    }

    @Transactional(readOnly = true)
    public WorkoutResponse get(UUID id, UUID coachId) {
        return toFull(requireWorkout(id, coachId));
    }

    /** Like {@link #get}, for callers that expect the workout may have been deleted. */
    @Transactional(readOnly = true)
    public Optional<WorkoutResponse> find(UUID id, UUID coachId) {
        return workoutRepository.findByIdAndCoachIdAndDeletedAtIsNull(id, coachId).map(this::toFull);
    }

    private WorkoutResponse toFull(Workout w) {
        UUID id = w.getId(), coachId = w.getCoachId();
        List<WorkoutSectionAssignment> assignments = assignmentRepository.findByWorkoutIdOrderByPositionAsc(id);
        List<WorkoutSectionResponse> sectionResponses = assignments.stream()
                .map(a -> {
                    WorkoutSectionResponse r = buildSectionResponseOrNull(a.getSectionId(), coachId);
                    return r == null ? null : new WorkoutSectionResponse(
                            r.id(), a.getId(), r.name(), r.sectionType(), r.description(),
                            r.format(), r.rounds(), r.durationSeconds(),
                            r.exercises(), r.createdAt(), r.updatedAt());
                })
                .filter(java.util.Objects::nonNull)
                .toList();
        return new WorkoutResponse(
                w.getId(), w.getName(), w.getDescription(), w.getEstimatedDurationMinutes(),
                w.getTags(), sectionResponses, w.getClientId(), w.getCreatedAt(), w.getUpdatedAt());
    }

    @Transactional
    public WorkoutSummaryResponse update(UUID id, UUID coachId, UpdateWorkoutRequest req) {
        Workout w = requireWorkout(id, coachId);
        if (StringUtils.hasText(req.name()))               w.setName(req.name());
        if (req.description() != null)                     w.setDescription(req.description());
        if (req.estimatedDurationMinutes() != null)        w.setEstimatedDurationMinutes(req.estimatedDurationMinutes());
        if (req.tags() != null)                            w.setTags(req.tags());
        return workoutMapper.toSummary(workoutRepository.save(w));
    }

    @Transactional
    public WorkoutResponse duplicate(UUID id, UUID coachId) {
        Workout original = requireWorkout(id, coachId);
        return get(copy(original, original.getName() + " (copy)", original.getClientId()).getId(), coachId);
    }

    /** A private copy one client's program can use, so changing it leaves the library workout alone. */
    @Transactional
    public Workout copyForClient(UUID id, UUID coachId, UUID clientId) {
        Workout original = requireWorkout(id, coachId);
        return copy(original, original.getName(), clientId);
    }

    /** Copies the sections and exercises too: sharing them would make an edit to the copy change the original. */
    private Workout copy(Workout original, String name, UUID clientId) {
        UUID coachId = original.getCoachId();
        Workout copy = workoutRepository.save(Workout.builder()
                .coachId(coachId)
                .clientId(clientId)
                .name(name)
                .description(original.getDescription())
                .estimatedDurationMinutes(original.getEstimatedDurationMinutes())
                .tags(original.getTags() == null ? null : List.copyOf(original.getTags()))
                .build());

        for (WorkoutSectionAssignment a : assignmentRepository.findByWorkoutIdOrderByPositionAsc(original.getId())) {
            WorkoutSection s = sectionRepository.findByIdAndCoachIdAndDeletedAtIsNull(a.getSectionId(), coachId).orElse(null);
            if (s == null) continue;
            assignmentRepository.save(WorkoutSectionAssignment.builder()
                    .workoutId(copy.getId()).sectionId(copySection(s, clientId).getId()).position(a.getPosition()).build());
        }
        return copy;
    }

    private WorkoutSection copySection(WorkoutSection s, UUID clientId) {
        WorkoutSection copy = sectionRepository.save(WorkoutSection.builder()
                .coachId(s.getCoachId()).clientId(clientId)
                .name(s.getName()).sectionType(s.getSectionType()).description(s.getDescription())
                .format(s.getFormat()).rounds(s.getRounds()).durationSeconds(s.getDurationSeconds())
                .build());
        sectionExerciseRepository.saveAll(sectionExerciseRepository.findBySectionIdOrderByPositionAsc(s.getId()).stream()
                .map(e -> WorkoutSectionExercise.builder()
                        .sectionId(copy.getId()).exerciseId(e.getExerciseId()).position(e.getPosition())
                        .sets(e.getSets()).reps(e.getReps()).durationSeconds(e.getDurationSeconds())
                        .restSeconds(e.getRestSeconds()).weight(e.getWeight())
                        .tempo(e.getTempo()).rpe(e.getRpe()).notes(e.getNotes())
                        .percentOfMax(e.getPercentOfMax()).increaseKg(e.getIncreaseKg())
                        .build()).toList());
        return copy;
    }

    /**
     * A library section put into one client's workout is copied, so changing it there leaves the
     * library alone. A new, still empty one that no workout uses is simply made theirs: the
     * builder creates a section first and attaches it second.
     */
    private WorkoutSection privateSection(WorkoutSection s, UUID clientId) {
        boolean brandNew = !assignmentRepository.existsBySectionId(s.getId())
                && sectionExerciseRepository.findBySectionIdOrderByPositionAsc(s.getId()).isEmpty();
        if (!brandNew) return copySection(s, clientId);
        s.setClientId(clientId);
        return sectionRepository.save(s);
    }

    @Transactional
    public void delete(UUID id, UUID coachId) {
        Workout w = requireWorkout(id, coachId);
        assignmentRepository.deleteByWorkoutId(id);
        w.setDeletedAt(Instant.now());
        workoutRepository.save(w);
    }

    // ── Workout → Sections (attach / detach) ──────────────────────────────────

    @Transactional
    public WorkoutResponse attachSection(UUID workoutId, UUID coachId, AttachSectionRequest req) {
        Workout workout = requireWorkout(workoutId, coachId);
        WorkoutSection section = sectionRepository.findByIdAndCoachIdAndDeletedAtIsNull(req.sectionId(), coachId)
                .orElseThrow(() -> NutriCoachException.notFound("Workout section not found"));
        if (workout.getClientId() != null && section.getClientId() == null) {
            section = privateSection(section, workout.getClientId());
        }

        int position = req.position() != null ? req.position()
                : assignmentRepository.findByWorkoutIdOrderByPositionAsc(workoutId).size();

        assignmentRepository.save(WorkoutSectionAssignment.builder()
                .workoutId(workoutId)
                .sectionId(section.getId())
                .position(position)
                .build());

        return get(workoutId, coachId);
    }

    @Transactional
    public void detachSection(UUID workoutId, UUID coachId, UUID assignmentId) {
        requireWorkout(workoutId, coachId);
        WorkoutSectionAssignment a = assignmentRepository.findByIdAndWorkoutId(assignmentId, workoutId)
                .orElseThrow(() -> NutriCoachException.notFound("Section assignment not found"));
        assignmentRepository.delete(a);
    }

    // ── Sections (standalone CRUD) ────────────────────────────────────────────

    @Transactional
    public WorkoutSectionResponse createSection(UUID coachId, CreateWorkoutSectionRequest req) {
        WorkoutSection s = WorkoutSection.builder()
                .coachId(coachId)
                .name(req.name())
                .sectionType(req.sectionType())
                .description(req.description())
                .build();
        applyFormat(s, req.format(), req.rounds(), req.durationSeconds());
        s = sectionRepository.save(s);
        return buildSectionResponse(s, List.of(), Map.of());
    }

    @Transactional(readOnly = true)
    public List<WorkoutSectionResponse> listSections(UUID coachId) {
        return sectionRepository.findByCoachIdAndClientIdIsNullAndDeletedAtIsNullOrderByNameAsc(coachId).stream()
                .map(s -> buildSectionResponseOrNull(s.getId(), coachId))
                .filter(java.util.Objects::nonNull)
                .toList();
    }

    @Transactional(readOnly = true)
    public WorkoutSectionResponse getSection(UUID id, UUID coachId) {
        WorkoutSectionResponse r = buildSectionResponseOrNull(id, coachId);
        if (r == null) throw NutriCoachException.notFound("Workout section not found");
        return r;
    }

    @Transactional
    public WorkoutSectionResponse updateSection(UUID id, UUID coachId, UpdateWorkoutSectionRequest req) {
        WorkoutSection s = requireSection(id, coachId);
        if (StringUtils.hasText(req.name()))    s.setName(req.name());
        if (req.sectionType() != null)          s.setSectionType(req.sectionType());
        if (req.description() != null)          s.setDescription(req.description());
        applyFormat(s, req.format(), req.rounds(), req.durationSeconds());
        sectionRepository.save(s);
        return getSection(id, coachId);
    }

    @Transactional
    public void deleteSection(UUID id, UUID coachId) {
        WorkoutSection s = requireSection(id, coachId);
        if (assignmentRepository.existsBySectionId(id)) {
            throw NutriCoachException.conflict("Section is used by one or more workouts");
        }
        sectionExerciseRepository.deleteBySectionId(id);
        s.setDeletedAt(Instant.now());
        sectionRepository.save(s);
    }

    // ── Sections → Exercises ──────────────────────────────────────────────────

    @Transactional
    public WorkoutSectionResponse addSectionExercise(UUID sectionId, UUID coachId, AddSectionExerciseRequest req) {
        requireSection(sectionId, coachId);
        exerciseRepository.findAvailableById(req.exerciseId(), coachId)
                .orElseThrow(() -> NutriCoachException.notFound("Exercise not found"));

        int position = req.position() != null ? req.position()
                : sectionExerciseRepository.findBySectionIdOrderByPositionAsc(sectionId).size();

        boolean share = req.percentOfMax() != null;
        if (share && req.increaseKg() != null) {
            throw NutriCoachException.badRequest("Choose a percent of max or an increase, not both");
        }
        sectionExerciseRepository.save(WorkoutSectionExercise.builder()
                .sectionId(sectionId)
                .exerciseId(req.exerciseId())
                .position(position)
                .sets(req.sets())
                .reps(req.reps())
                .durationSeconds(req.durationSeconds())
                .restSeconds(req.restSeconds())
                .weight(share ? null : req.weight())
                .percentOfMax(req.percentOfMax())
                .increaseKg(req.increaseKg())
                .tempo(req.tempo())
                .rpe(req.rpe())
                .notes(req.notes())
                .build());

        return getSection(sectionId, coachId);
    }

    @Transactional
    public WorkoutSectionResponse updateSectionExercise(UUID sectionId, UUID coachId, UUID entryId,
                                                        PatchSectionExerciseRequest req) {
        requireSection(sectionId, coachId);
        WorkoutSectionExercise entry = sectionExerciseRepository.findByIdAndSectionId(entryId, sectionId)
                .orElseThrow(() -> NutriCoachException.notFound("Section exercise not found"));
        if (req.position() != null)         entry.setPosition(req.position());
        if (req.sets() != null)             entry.setSets(zeroToNull(req.sets()));
        if (req.reps() != null)             entry.setReps(zeroToNull(req.reps()));
        if (req.durationSeconds() != null)  entry.setDurationSeconds(zeroToNull(req.durationSeconds()));
        if (req.restSeconds() != null)      entry.setRestSeconds(zeroToNull(req.restSeconds()));
        if (req.weight() != null)           entry.setWeight(blankToNull(req.weight()));
        if (req.increaseKg() != null)       entry.setIncreaseKg(req.increaseKg().signum() == 0 ? null : req.increaseKg());
        if (req.percentOfMax() != null)     entry.setPercentOfMax(zeroToNull(req.percentOfMax()));
        boolean share = entry.getPercentOfMax() != null, own = StringUtils.hasText(req.weight())
                || (req.increaseKg() != null && req.increaseKg().signum() > 0);
        if (share && req.percentOfMax() != null && own) {
            throw NutriCoachException.badRequest("Choose a percent of max or a weight, not both");
        }
        if (share && own) {
            entry.setPercentOfMax(null);
        } else if (share) {
            entry.setWeight(null);
            entry.setIncreaseKg(null);
        }
        if (req.tempo() != null)            entry.setTempo(blankToNull(req.tempo()));
        if (req.rpe() != null)              entry.setRpe(req.rpe().signum() == 0 ? null : req.rpe());
        if (req.notes() != null)            entry.setNotes(blankToNull(req.notes()));
        sectionExerciseRepository.save(entry);
        return getSection(sectionId, coachId);
    }

    @Transactional
    public WorkoutSectionResponse reorderSectionExercises(UUID sectionId, UUID coachId, ReorderRequest req) {
        requireSection(sectionId, coachId);
        List<WorkoutSectionExercise> entries = sectionExerciseRepository.findBySectionIdOrderByPositionAsc(sectionId);
        Map<UUID, WorkoutSectionExercise> byId = entries.stream()
                .collect(Collectors.toMap(WorkoutSectionExercise::getId, e -> e));
        if (req.orderedIds().size() != entries.size() || !byId.keySet().containsAll(req.orderedIds())) {
            throw NutriCoachException.badRequest("orderedIds must contain every entry id in this section exactly once");
        }
        for (int i = 0; i < req.orderedIds().size(); i++) {
            byId.get(req.orderedIds().get(i)).setPosition(i);
        }
        sectionExerciseRepository.saveAll(entries);
        return getSection(sectionId, coachId);
    }

    @Transactional
    public WorkoutResponse reorderWorkoutSections(UUID workoutId, UUID coachId, ReorderRequest req) {
        requireWorkout(workoutId, coachId);
        List<WorkoutSectionAssignment> assignments = assignmentRepository.findByWorkoutIdOrderByPositionAsc(workoutId);
        Map<UUID, WorkoutSectionAssignment> byId = assignments.stream()
                .collect(Collectors.toMap(WorkoutSectionAssignment::getId, a -> a));
        if (req.orderedIds().size() != assignments.size() || !byId.keySet().containsAll(req.orderedIds())) {
            throw NutriCoachException.badRequest("orderedIds must contain every assignment id in this workout exactly once");
        }
        for (int i = 0; i < req.orderedIds().size(); i++) {
            byId.get(req.orderedIds().get(i)).setPosition(i);
        }
        assignmentRepository.saveAll(assignments);
        return get(workoutId, coachId);
    }

    @Transactional
    public void removeSectionExercise(UUID sectionId, UUID coachId, UUID entryId) {
        requireSection(sectionId, coachId);
        WorkoutSectionExercise entry = sectionExerciseRepository.findByIdAndSectionId(entryId, sectionId)
                .orElseThrow(() -> NutriCoachException.notFound("Section exercise not found"));
        sectionExerciseRepository.delete(entry);
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private static void applyFormat(WorkoutSection s, WorkoutSection.Format format, Integer rounds, Integer durationSeconds) {
        if (format != null)          s.setFormat(format);
        if (rounds != null)          s.setRounds(zeroToNull(rounds));
        if (durationSeconds != null) s.setDurationSeconds(zeroToNull(durationSeconds));
        if (s.getFormat() == WorkoutSection.Format.STRAIGHT) {
            s.setRounds(null);
            s.setDurationSeconds(null);
        }
    }

    private static Integer zeroToNull(Integer value) {
        return value == null || value == 0 ? null : value;
    }

    private static String blankToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private WorkoutSectionResponse buildSectionResponseOrNull(UUID sectionId, UUID coachId) {
        return sectionRepository.findByIdAndCoachIdAndDeletedAtIsNull(sectionId, coachId)
                .map(s -> {
                    List<WorkoutSectionExercise> entries = sectionExerciseRepository.findBySectionIdOrderByPositionAsc(s.getId());
                    List<UUID> exerciseIds = entries.stream().map(WorkoutSectionExercise::getExerciseId).distinct().toList();
                    Map<UUID, String> exerciseNames = exerciseIds.isEmpty() ? Map.of() :
                            exerciseRepository.findAllById(exerciseIds).stream()
                                    .collect(Collectors.toMap(Exercise::getId, Exercise::getName));
                    return buildSectionResponse(s, entries, exerciseNames);
                })
                .orElse(null);
    }

    private WorkoutSectionResponse buildSectionResponse(WorkoutSection s,
                                                        List<WorkoutSectionExercise> entries,
                                                        Map<UUID, String> exerciseNames) {
        List<SectionExerciseResponse> items = entries.stream()
                .map(e -> new SectionExerciseResponse(
                        e.getId(), e.getExerciseId(),
                        exerciseNames.getOrDefault(e.getExerciseId(), "Unknown"),
                        e.getPosition(), e.getSets(), e.getReps(),
                        e.getDurationSeconds(), e.getRestSeconds(), e.getWeight(),
                        e.getTempo(), e.getRpe(), e.getNotes(),
                        e.getPercentOfMax(), e.getIncreaseKg()))
                .toList();
        return new WorkoutSectionResponse(s.getId(), null, s.getName(), s.getSectionType(),
                s.getDescription(), s.getFormat(), s.getRounds(), s.getDurationSeconds(), items, s.getCreatedAt(), s.getUpdatedAt());
    }

    private Workout requireWorkout(UUID id, UUID coachId) {
        return workoutRepository.findByIdAndCoachIdAndDeletedAtIsNull(id, coachId)
                .orElseThrow(() -> NutriCoachException.notFound("Workout not found"));
    }

    private WorkoutSection requireSection(UUID id, UUID coachId) {
        return sectionRepository.findByIdAndCoachIdAndDeletedAtIsNull(id, coachId)
                .orElseThrow(() -> NutriCoachException.notFound("Workout section not found"));
    }
}
