package com.nutricoach.health.controller;

import com.nutricoach.common.response.ApiResponse;
import com.nutricoach.common.security.SecurityUtils;
import com.nutricoach.health.dto.HealthDay;
import com.nutricoach.health.dto.SaveHealthRequest;
import com.nutricoach.health.service.HealthService;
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
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Steps and sleep", description = "What the client's phone recorded")
public class HealthController {

    private final HealthService healthService;
    private final SecurityUtils securityUtils;

    @PutMapping("/api/v1/portal/health")
    @PreAuthorize("hasRole('CLIENT')")
    @Operation(summary = "Send my steps and sleep", description = "Also fills in habits my coach linked to them. Safe to send again.")
    public ResponseEntity<ApiResponse<Void>> save(@Valid @RequestBody SaveHealthRequest request) {
        healthService.save(securityUtils.getCurrentClientId(), securityUtils.getCurrentCoachIdFromToken(), request.days());
        return ResponseEntity.ok(ApiResponse.ok(null));
    }

    @DeleteMapping("/api/v1/portal/health")
    @PreAuthorize("hasRole('CLIENT')")
    @Operation(summary = "Delete all my steps and sleep")
    public ResponseEntity<ApiResponse<Void>> delete() {
        healthService.deleteAll(securityUtils.getCurrentClientId(), securityUtils.getCurrentCoachIdFromToken());
        return ResponseEntity.ok(ApiResponse.ok(null));
    }

    @GetMapping("/api/v1/clients/{clientId}/health")
    @PreAuthorize("hasRole('COACH')")
    @Operation(summary = "A client's steps and sleep, newest first")
    public ResponseEntity<ApiResponse<List<HealthDay>>> list(@PathVariable UUID clientId, @RequestParam(defaultValue = "30") int days) {
        return ResponseEntity.ok(ApiResponse.ok(healthService.list(clientId, securityUtils.getCurrentCoachId(), days)));
    }
}
