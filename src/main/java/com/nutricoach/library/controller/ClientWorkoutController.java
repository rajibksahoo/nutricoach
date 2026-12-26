package com.nutricoach.library.controller;

import com.nutricoach.library.dto.ExerciseMaxResponse;
import com.nutricoach.library.dto.SetExerciseMaxRequest;
import com.nutricoach.library.service.ExerciseMaxService;
import com.nutricoach.common.response.ApiResponse;
import com.nutricoach.common.security.SecurityUtils;
import com.nutricoach.library.dto.ClientScheduledWorkoutResponse;
import com.nutricoach.library.dto.CompleteWorkoutRequest;
import com.nutricoach.library.dto.CompletedWorkoutResponse;
import com.nutricoach.library.dto.ExerciseHistoryResponse;
import com.nutricoach.library.dto.PersonalBestResponse;
import com.nutricoach.library.dto.WorkoutSessionResponse;
import com.nutricoach.library.service.PortalWorkoutService;
import com.nutricoach.library.service.WorkoutLogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/portal/workouts")
@RequiredArgsConstructor
@PreAuthorize("hasRole('CLIENT')")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Client Portal — Workouts", description = "Upcoming workouts from the client's assigned programs")
public class ClientWorkoutController {

    private final PortalWorkoutService portalWorkoutService;
    private final WorkoutLogService workoutLogService;
    private final ExerciseMaxService exerciseMaxService;
    private final SecurityUtils securityUtils;

    @GetMapping
    @Operation(summary = "Get my upcoming workouts",
            description = "Derived live from assigned programs: each program day's workout dated from the assignment start date, today onward")
    public ResponseEntity<ApiResponse<List<ClientScheduledWorkoutResponse>>> getUpcoming() {
        UUID clientId = securityUtils.getCurrentClientId();
        UUID coachId  = securityUtils.getCurrentCoachIdFromToken();
        return ResponseEntity.ok(ApiResponse.ok(portalWorkoutService.listUpcoming(clientId, coachId)));
    }

    @GetMapping("/anytime")
    @Operation(summary = "Get my anytime workouts",
            description = "Workouts my coach assigned without a date. Each is dated today, so it can be completed today, and is open again tomorrow")
    public ResponseEntity<ApiResponse<List<ClientScheduledWorkoutResponse>>> getAnytime() {
        UUID clientId = securityUtils.getCurrentClientId();
        UUID coachId  = securityUtils.getCurrentCoachIdFromToken();
        return ResponseEntity.ok(ApiResponse.ok(portalWorkoutService.listAnytime(clientId, coachId)));
    }

    @GetMapping("/missed")
    @Operation(summary = "Get the workouts I missed",
            description = "Dated workouts from the last 7 days I have not done, most recent first. They can still be completed")
    public ResponseEntity<ApiResponse<List<ClientScheduledWorkoutResponse>>> getMissed() {
        UUID clientId = securityUtils.getCurrentClientId();
        UUID coachId  = securityUtils.getCurrentCoachIdFromToken();
        return ResponseEntity.ok(ApiResponse.ok(portalWorkoutService.listMissed(clientId, coachId)));
    }

    @GetMapping("/{workoutId}/session")
    @Operation(summary = "Get one of my workouts in full, to do it or look back at it",
            description = "Videos, instructions and targets for each exercise, the sets I logged, and what I did last time")
    public ResponseEntity<ApiResponse<WorkoutSessionResponse>> getSession(
            @PathVariable UUID workoutId, @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        UUID clientId = securityUtils.getCurrentClientId();
        UUID coachId  = securityUtils.getCurrentCoachIdFromToken();
        return ResponseEntity.ok(ApiResponse.ok(portalWorkoutService.session(clientId, coachId, workoutId, date)));
    }

    @GetMapping("/personal-bests")
    @Operation(summary = "Get my best set of each exercise")
    public ResponseEntity<ApiResponse<List<PersonalBestResponse>>> getPersonalBests() {
        UUID clientId = securityUtils.getCurrentClientId();
        UUID coachId  = securityUtils.getCurrentCoachIdFromToken();
        return ResponseEntity.ok(ApiResponse.ok(workoutLogService.personalBests(clientId, coachId)));
    }

    @GetMapping("/exercises/{exerciseId}/history")
    @Operation(summary = "Get what I have logged for one exercise, newest first")
    public ResponseEntity<ApiResponse<ExerciseHistoryResponse>> getExerciseHistory(@PathVariable UUID exerciseId) {
        UUID clientId = securityUtils.getCurrentClientId();
        UUID coachId  = securityUtils.getCurrentCoachIdFromToken();
        return ResponseEntity.ok(ApiResponse.ok(workoutLogService.history(clientId, coachId, exerciseId)));
    }

    @PutMapping("/exercises/{exerciseId}/max")
    @Operation(summary = "Type in the most I can lift once", description = "Weights set as a percent of my max follow from it")
    public ResponseEntity<ApiResponse<ExerciseMaxResponse>> setMax(
            @PathVariable UUID exerciseId, @Valid @RequestBody SetExerciseMaxRequest request) {
        UUID clientId = securityUtils.getCurrentClientId();
        UUID coachId  = securityUtils.getCurrentCoachIdFromToken();
        return ResponseEntity.ok(ApiResponse.ok(exerciseMaxService.set(clientId, coachId, exerciseId, request.weightKg())));
    }

    @PostMapping("/complete")
    @Operation(summary = "Mark a scheduled workout as completed",
            description = "Marks one of my upcoming or anytime workouts done. Idempotent — "
                    + "re-completing the same (workout, date) returns success without a duplicate row. "
                    + "Returns the workout with completed=true.")
    public ResponseEntity<ApiResponse<CompletedWorkoutResponse>> complete(
            @Valid @RequestBody CompleteWorkoutRequest request) {
        UUID clientId = securityUtils.getCurrentClientId();
        UUID coachId  = securityUtils.getCurrentCoachIdFromToken();
        CompletedWorkoutResponse result = portalWorkoutService.complete(clientId, coachId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(result));
    }
}
