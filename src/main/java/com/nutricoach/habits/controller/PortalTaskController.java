package com.nutricoach.habits.controller;

import com.nutricoach.common.response.ApiResponse;
import com.nutricoach.common.security.SecurityUtils;
import com.nutricoach.habits.dto.LogTaskRequest;
import com.nutricoach.habits.dto.TaskResponse;
import com.nutricoach.habits.service.TaskService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/portal/tasks")
@RequiredArgsConstructor
@PreAuthorize("hasRole('CLIENT')")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Client Portal — Habits and tasks", description = "What the coach asked for, and logging it")
public class PortalTaskController {

    private final TaskService taskService;
    private final SecurityUtils securityUtils;

    @GetMapping
    @Operation(summary = "Get my habits and tasks", description = "With the last two weeks of what I logged")
    public ResponseEntity<ApiResponse<List<TaskResponse>>> getMyTasks() {
        return ResponseEntity.ok(ApiResponse.ok(taskService.forClient(
                securityUtils.getCurrentClientId(), securityUtils.getCurrentCoachIdFromToken())));
    }

    @PutMapping("/{taskId}/log")
    @Operation(summary = "Log one day of a habit, or tick off a task", description = "Replaces what was logged for that day")
    public ResponseEntity<ApiResponse<TaskResponse>> logMyTask(
            @PathVariable UUID taskId, @Valid @RequestBody LogTaskRequest request) {
        return ResponseEntity.ok(ApiResponse.ok("Logged", taskService.log(taskId,
                securityUtils.getCurrentClientId(), securityUtils.getCurrentCoachIdFromToken(), request)));
    }
}
