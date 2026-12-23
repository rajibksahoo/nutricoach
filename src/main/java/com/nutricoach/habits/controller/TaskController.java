package com.nutricoach.habits.controller;

import com.nutricoach.common.response.ApiResponse;
import com.nutricoach.common.security.SecurityUtils;
import com.nutricoach.habits.dto.AssignTaskRequest;
import com.nutricoach.habits.dto.SaveTaskRequest;
import com.nutricoach.habits.dto.TaskResponse;
import com.nutricoach.habits.service.TaskService;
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
@Tag(name = "Habits and tasks", description = "The coach's library, and what each client was given")
@SecurityRequirement(name = "bearerAuth")
public class TaskController {

    private final TaskService taskService;
    private final SecurityUtils securityUtils;

    @GetMapping("/api/v1/tasks")
    @Operation(summary = "List my library of habits and tasks")
    public ResponseEntity<ApiResponse<List<TaskResponse>>> listLibraryTasks() {
        return ResponseEntity.ok(ApiResponse.ok(taskService.library(securityUtils.getCurrentCoachId())));
    }

    @PostMapping("/api/v1/tasks")
    @Operation(summary = "Add a habit or task to my library")
    public ResponseEntity<ApiResponse<TaskResponse>> createLibraryTask(@Valid @RequestBody SaveTaskRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok("Saved to your library",
                taskService.create(securityUtils.getCurrentCoachId(), null, request)));
    }

    @PutMapping("/api/v1/tasks/{taskId}")
    @Operation(summary = "Change a habit or task", description = "From the library or from a client")
    public ResponseEntity<ApiResponse<TaskResponse>> updateTask(
            @PathVariable UUID taskId, @Valid @RequestBody SaveTaskRequest request) {
        return ResponseEntity.ok(ApiResponse.ok("Saved",
                taskService.update(taskId, securityUtils.getCurrentCoachId(), request)));
    }

    @DeleteMapping("/api/v1/tasks/{taskId}")
    @Operation(summary = "Remove a habit or task", description = "From the library or from a client. Soft delete.")
    public ResponseEntity<ApiResponse<Void>> deleteTask(@PathVariable UUID taskId) {
        taskService.delete(taskId, securityUtils.getCurrentCoachId());
        return ResponseEntity.ok(ApiResponse.ok("Removed", null));
    }

    @PostMapping("/api/v1/tasks/{taskId}/assign")
    @Operation(summary = "Give a library habit or task to clients", description = "Returns how many clients got it")
    public ResponseEntity<ApiResponse<Integer>> assignTask(
            @PathVariable UUID taskId, @Valid @RequestBody AssignTaskRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok("Assigned",
                taskService.assign(taskId, securityUtils.getCurrentCoachId(), request)));
    }

    @GetMapping("/api/v1/clients/{clientId}/tasks")
    @Operation(summary = "Get a client's habits and tasks", description = "With the last two weeks of what they logged")
    public ResponseEntity<ApiResponse<List<TaskResponse>>> listClientTasks(@PathVariable UUID clientId) {
        return ResponseEntity.ok(ApiResponse.ok(taskService.forClient(clientId, securityUtils.getCurrentCoachId())));
    }

    @PostMapping("/api/v1/clients/{clientId}/tasks")
    @Operation(summary = "Give a client a habit or task")
    public ResponseEntity<ApiResponse<TaskResponse>> createClientTask(
            @PathVariable UUID clientId, @Valid @RequestBody SaveTaskRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok("Added",
                taskService.create(securityUtils.getCurrentCoachId(), clientId, request)));
    }
}
