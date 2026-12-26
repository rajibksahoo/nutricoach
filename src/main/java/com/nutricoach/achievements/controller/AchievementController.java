package com.nutricoach.achievements.controller;

import com.nutricoach.achievements.dto.AchievementsResponse;
import com.nutricoach.achievements.service.AchievementService;
import com.nutricoach.common.response.ApiResponse;
import com.nutricoach.common.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Streaks and badges", description = "What a client has kept up, worked out from their logs")
public class AchievementController {

    private final AchievementService achievementService;
    private final SecurityUtils securityUtils;

    @GetMapping("/api/v1/portal/achievements")
    @PreAuthorize("hasRole('CLIENT')")
    @Operation(summary = "My streak and badges")
    public ResponseEntity<ApiResponse<AchievementsResponse>> mine() {
        return ResponseEntity.ok(ApiResponse.ok(achievementService.forClient(
                securityUtils.getCurrentClientId(), securityUtils.getCurrentCoachIdFromToken())));
    }

    @GetMapping("/api/v1/clients/{clientId}/achievements")
    @PreAuthorize("hasRole('COACH')")
    @Operation(summary = "A client's streak and badges")
    public ResponseEntity<ApiResponse<AchievementsResponse>> forClient(@PathVariable UUID clientId) {
        return ResponseEntity.ok(ApiResponse.ok(achievementService.forClient(clientId, securityUtils.getCurrentCoachId())));
    }
}
