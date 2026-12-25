package com.nutricoach.library.controller;

import com.nutricoach.library.dto.ExerciseMaxResponse;
import com.nutricoach.library.dto.SetExerciseMaxRequest;
import com.nutricoach.library.service.ExerciseMaxService;
import com.nutricoach.common.response.ApiResponse;
import com.nutricoach.common.security.SecurityUtils;
import com.nutricoach.library.dto.ClientAssignmentsResponse;
import com.nutricoach.library.dto.ExerciseHistoryResponse;
import com.nutricoach.library.dto.PersonalBestResponse;
import com.nutricoach.library.dto.ProgramAssignmentResponse;
import com.nutricoach.library.dto.WorkoutLogResponse;
import com.nutricoach.library.service.ClientTrainingService;
import com.nutricoach.library.service.ProgramAssignmentService;
import com.nutricoach.library.service.WorkoutLogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@PreAuthorize("hasRole('COACH')")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Library — Assignments & Schedules", description = "Assign workouts to clients and schedule them for specific dates")
public class ClientTrainingController {

    private final ClientTrainingService clientTrainingService;
    private final ProgramAssignmentService programAssignmentService;
    private final WorkoutLogService workoutLogService;
    private final ExerciseMaxService exerciseMaxService;
    private final SecurityUtils securityUtils;

    @GetMapping("/api/v1/library/clients/{clientId}/assignments")
    @Operation(summary = "List the programs and workouts assigned to a client (coach-side Training tab)")
    public ResponseEntity<ApiResponse<ClientAssignmentsResponse>> listAssignments(@PathVariable UUID clientId) {
        UUID coachId = securityUtils.getCurrentCoachId();
        return ResponseEntity.ok(ApiResponse.ok(clientTrainingService.listForClient(clientId, coachId)));
    }

    @PostMapping("/api/v1/library/clients/{clientId}/program-assignments/{assignmentId}/customize")
    @Operation(summary = "Give a client their own copy of an assigned program",
            description = "The coach can then change it for this client alone. Safe to call again: a client has one copy.")
    public ResponseEntity<ApiResponse<ProgramAssignmentResponse>> customizeProgram(
            @PathVariable UUID clientId, @PathVariable UUID assignmentId) {
        UUID coachId = securityUtils.getCurrentCoachId();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(programAssignmentService.customize(assignmentId, clientId, coachId)));
    }

    @GetMapping("/api/v1/library/clients/{clientId}/workout-log")
    @Operation(summary = "The client's latest finished workouts, planned beside done")
    public ResponseEntity<ApiResponse<List<WorkoutLogResponse>>> workoutLog(@PathVariable UUID clientId) {
        UUID coachId = securityUtils.getCurrentCoachId();
        return ResponseEntity.ok(ApiResponse.ok(workoutLogService.recentLog(clientId, coachId)));
    }

    @GetMapping("/api/v1/library/clients/{clientId}/personal-bests")
    @Operation(summary = "The client's best set of each exercise")
    public ResponseEntity<ApiResponse<List<PersonalBestResponse>>> personalBests(@PathVariable UUID clientId) {
        UUID coachId = securityUtils.getCurrentCoachId();
        return ResponseEntity.ok(ApiResponse.ok(workoutLogService.personalBests(clientId, coachId)));
    }

    @GetMapping("/api/v1/library/clients/{clientId}/exercises/{exerciseId}/history")
    @Operation(summary = "What a client has logged for one exercise, newest first")
    public ResponseEntity<ApiResponse<ExerciseHistoryResponse>> exerciseHistory(
            @PathVariable UUID clientId, @PathVariable UUID exerciseId) {
        UUID coachId = securityUtils.getCurrentCoachId();
        return ResponseEntity.ok(ApiResponse.ok(workoutLogService.history(clientId, coachId, exerciseId)));
    }

    @GetMapping("/api/v1/library/clients/{clientId}/exercise-maxes")
    @Operation(summary = "The most the client can lift once, per exercise",
            description = "Typed in by the coach or the client, or else estimated from sets of 1 to 10 reps in the last 90 days")
    public ResponseEntity<ApiResponse<List<ExerciseMaxResponse>>> exerciseMaxes(@PathVariable UUID clientId) {
        UUID coachId = securityUtils.getCurrentCoachId();
        return ResponseEntity.ok(ApiResponse.ok(exerciseMaxService.list(clientId, coachId)));
    }

    @PutMapping("/api/v1/library/clients/{clientId}/exercise-maxes/{exerciseId}")
    @Operation(summary = "Type in a client's max for one exercise")
    public ResponseEntity<ApiResponse<ExerciseMaxResponse>> setExerciseMax(
            @PathVariable UUID clientId, @PathVariable UUID exerciseId, @Valid @RequestBody SetExerciseMaxRequest request) {
        UUID coachId = securityUtils.getCurrentCoachId();
        return ResponseEntity.ok(ApiResponse.ok(exerciseMaxService.set(clientId, coachId, exerciseId, request.weightKg())));
    }

    @DeleteMapping("/api/v1/library/clients/{clientId}/exercise-maxes/{exerciseId}")
    @Operation(summary = "Drop a typed-in max and go back to the estimate")
    public ResponseEntity<ApiResponse<Void>> removeExerciseMax(@PathVariable UUID clientId, @PathVariable UUID exerciseId) {
        exerciseMaxService.remove(clientId, securityUtils.getCurrentCoachId(), exerciseId);
        return ResponseEntity.ok(ApiResponse.ok(null));
    }
}
