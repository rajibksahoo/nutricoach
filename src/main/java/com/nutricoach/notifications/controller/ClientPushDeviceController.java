package com.nutricoach.notifications.controller;

import com.nutricoach.common.response.ApiResponse;
import com.nutricoach.common.security.SecurityUtils;
import com.nutricoach.notifications.dto.PushDeviceResponse;
import com.nutricoach.notifications.dto.PushKeyResponse;
import com.nutricoach.notifications.dto.RegisterPushDeviceRequest;
import com.nutricoach.notifications.service.PushService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/portal/push")
@RequiredArgsConstructor
@PreAuthorize("hasRole('CLIENT')")
@Tag(name = "Client Portal — Push Notifications", description = "The client's browsers and phones")
@SecurityRequirement(name = "bearerAuth")
public class ClientPushDeviceController {

    private final PushService pushService;
    private final SecurityUtils securityUtils;

    @GetMapping("/key")
    @Operation(summary = "Key for browser push", description = "No publicKey means browser push is not set up")
    public ResponseEntity<ApiResponse<PushKeyResponse>> key() {
        return ResponseEntity.ok(ApiResponse.ok(pushService.publicKey()));
    }

    @PostMapping("/devices")
    @Operation(summary = "Turn push on for this device", description = "Safe to repeat")
    public ResponseEntity<ApiResponse<PushDeviceResponse>> register(
            @Valid @RequestBody RegisterPushDeviceRequest request) {
        PushDeviceResponse device = pushService.register(
                securityUtils.getCurrentCoachIdFromToken(), securityUtils.getCurrentClientId(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok("Notifications are on", device));
    }

    @DeleteMapping("/devices/{id}")
    @Operation(summary = "Turn push off for this device")
    public ResponseEntity<ApiResponse<Void>> unregister(@PathVariable UUID id) {
        pushService.unregister(securityUtils.getCurrentCoachIdFromToken(), securityUtils.getCurrentClientId(), id);
        return ResponseEntity.ok(ApiResponse.ok("Notifications are off", null));
    }
}
