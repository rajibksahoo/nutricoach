package com.nutricoach.library.service;

import com.nutricoach.client.entity.Client;
import com.nutricoach.client.repository.ClientRepository;
import com.nutricoach.common.exception.NutriCoachException;
import com.nutricoach.library.dto.AssignProgramRequest;
import com.nutricoach.library.dto.ProgramAssignmentResponse;
import com.nutricoach.library.entity.ClientProgramAssignment;
import com.nutricoach.library.entity.Program;
import com.nutricoach.library.entity.ProgramDay;
import com.nutricoach.library.repository.ClientProgramAssignmentRepository;
import com.nutricoach.library.repository.ClientWorkoutCompletionRepository;
import com.nutricoach.library.repository.ProgramDayRepository;
import com.nutricoach.library.repository.ProgramRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
public class ProgramAssignmentService {

    private final ClientProgramAssignmentRepository assignmentRepository;
    private final ProgramRepository programRepository;
    private final ClientRepository clientRepository;
    private final ProgramDayRepository programDayRepository;
    private final ClientWorkoutCompletionRepository completionRepository;
    private final WorkoutService workoutService;

    @Transactional
    public List<ProgramAssignmentResponse> assign(UUID programId, UUID coachId, AssignProgramRequest req) {
        if (requireProgram(programId, coachId).getClientId() != null) {
            throw NutriCoachException.badRequest("This program was changed for one client. Assign the original instead.");
        }
        List<ClientProgramAssignment> current = activeAssignments(programId, coachId);
        List<ProgramAssignmentResponse> result = new ArrayList<>();
        for (UUID clientId : req.clientIds()) {
            requireClient(clientId, coachId).start();
            ClientProgramAssignment existing = current.stream()
                    .filter(a -> a.getClientId().equals(clientId)).findFirst().orElse(null);
            if (existing != null) {
                result.add(toResponse(existing));
                continue;
            }
            ClientProgramAssignment saved = assignmentRepository.save(ClientProgramAssignment.builder()
                    .coachId(coachId)
                    .clientId(clientId)
                    .programId(programId)
                    .assignedAt(Instant.now())
                    .startDate(req.startDate())
                    .notes(req.notes())
                    .build());
            result.add(toResponse(saved));
        }
        return result;
    }

    @Transactional(readOnly = true)
    public List<ProgramAssignmentResponse> listByProgram(UUID programId, UUID coachId) {
        requireProgram(programId, coachId);
        return activeAssignments(programId, coachId).stream().map(this::toResponse).toList();
    }

    /**
     * Gives one client their own copy of the program they are on, so the coach can change
     * it for them alone. Days that are over, or already done today, keep the original
     * workout: they are history, and the client's log points at it.
     */
    @Transactional
    public ProgramAssignmentResponse customize(UUID assignmentId, UUID clientId, UUID coachId) {
        ClientProgramAssignment a = assignmentRepository.findByIdAndCoachIdAndDeletedAtIsNull(assignmentId, coachId)
                .filter(x -> x.getClientId().equals(clientId))
                .orElseThrow(() -> NutriCoachException.notFound("Assignment not found"));
        Program source = requireProgram(a.getProgramId(), coachId);
        if (source.getClientId() != null) return toResponse(a);

        Program copy = programRepository.save(Program.builder()
                .coachId(coachId).clientId(clientId).sourceProgramId(source.getId())
                .name(source.getName()).description(source.getDescription())
                .weeks(source.getWeeks()).durationDays(source.getDurationDays())
                .modality(source.getModality()).experienceLevel(source.getExperienceLevel())
                .tags(source.getTags() == null ? null : List.copyOf(source.getTags()))
                .coverGradient(source.getCoverGradient())
                .build());

        LocalDate today = LocalDate.now(ZoneId.systemDefault());
        LocalDate startDate = PortalWorkoutService.startDate(a);
        // A workout used on several days stays one workout in the copy, as it is in the original.
        Map<UUID, UUID> copies = new HashMap<>();
        List<ProgramDay> days = new ArrayList<>();
        for (ProgramDay day : programDayRepository.findByProgramIdOrderByDayNumberAsc(source.getId())) {
            LocalDate date = startDate.plusDays(day.getDayNumber() - 1L);
            UUID workoutId = day.getWorkoutId();
            boolean over = date.isBefore(today) || (date.equals(today) && workoutId != null && completionRepository
                    .findByCoachIdAndClientIdAndWorkoutIdAndWorkoutDateAndDeletedAtIsNull(coachId, clientId, workoutId, date)
                    .isPresent());
            if (workoutId != null && !over) {
                if (!copies.containsKey(workoutId)) {
                    // A deleted workout can still be on a program day. There is nothing to copy, so leave it.
                    copies.put(workoutId, workoutService.find(workoutId, coachId)
                            .map(w -> workoutService.copyForClient(w.id(), coachId, clientId).getId()).orElse(workoutId));
                }
                workoutId = copies.get(workoutId);
            }
            days.add(ProgramDay.builder()
                    .programId(copy.getId()).dayNumber(day.getDayNumber())
                    .workoutId(workoutId).notes(day.getNotes()).build());
        }
        // Last, after the workouts they point to: order_inserts writes table by table, in the order each was first used.
        programDayRepository.saveAll(days);

        a.setProgramId(copy.getId());
        return toResponse(assignmentRepository.save(a));
    }

    @Transactional
    public void unassign(UUID programId, UUID assignmentId, UUID coachId) {
        requireProgram(programId, coachId);
        ClientProgramAssignment a = assignmentRepository.findByIdAndCoachIdAndDeletedAtIsNull(assignmentId, coachId)
                .orElseThrow(() -> NutriCoachException.notFound("Assignment not found"));
        boolean belongs = a.getProgramId().equals(programId)
                || programId.equals(requireProgram(a.getProgramId(), coachId).getSourceProgramId());
        if (!belongs) {
            throw NutriCoachException.notFound("Assignment not found");
        }
        a.setDeletedAt(Instant.now());
        assignmentRepository.save(a);
    }

    /** Everyone on this program, including clients who have their own copy of it. */
    private List<ClientProgramAssignment> activeAssignments(UUID programId, UUID coachId) {
        return Stream.concat(Stream.of(programId), programRepository
                        .findByCoachIdAndSourceProgramIdAndDeletedAtIsNull(coachId, programId).stream().map(Program::getId))
                .flatMap(id -> assignmentRepository.findByProgramIdAndDeletedAtIsNull(id).stream())
                .filter(a -> a.getCoachId().equals(coachId)).toList();
    }

    private Program requireProgram(UUID programId, UUID coachId) {
        return programRepository.findByIdAndCoachIdAndDeletedAtIsNull(programId, coachId)
                .orElseThrow(() -> NutriCoachException.notFound("Program not found"));
    }

    private Client requireClient(UUID clientId, UUID coachId) {
        return clientRepository.findByIdAndCoachIdAndDeletedAtIsNull(clientId, coachId)
                .orElseThrow(() -> NutriCoachException.notFound("Client not found"));
    }

    private ProgramAssignmentResponse toResponse(ClientProgramAssignment a) {
        return new ProgramAssignmentResponse(
                a.getId(), a.getClientId(), a.getProgramId(),
                a.getAssignedAt(), a.getStartDate(), a.getNotes());
    }
}
