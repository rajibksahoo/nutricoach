package com.nutricoach.messaging.controller;

import com.nutricoach.common.response.ApiResponse;
import com.nutricoach.common.security.SecurityUtils;
import com.nutricoach.messaging.dto.ScheduleMessageRequest;
import com.nutricoach.messaging.dto.ScheduledMessageResponse;
import com.nutricoach.messaging.dto.WelcomeSeries;
import com.nutricoach.messaging.service.ScheduledMessageService;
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
@RequestMapping("/api/v1/messages")
@RequiredArgsConstructor
@PreAuthorize("hasRole('COACH')")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Messages later", description = "Messages sent at a chosen time, and the welcome series for new clients")
public class ScheduledMessageController {

    private final ScheduledMessageService scheduledMessageService;
    private final SecurityUtils securityUtils;

    @GetMapping("/scheduled")
    @Operation(summary = "List what is still to be sent", description = "Soonest first, with anything that could not be sent in the last week")
    public ResponseEntity<ApiResponse<List<ScheduledMessageResponse>>> list() {
        return ResponseEntity.ok(ApiResponse.ok(scheduledMessageService.list(securityUtils.getCurrentCoachId())));
    }

    @PostMapping("/scheduled")
    @Operation(summary = "Send a message later", description = "Goes out within a minute of its time. {name} becomes the client's first name.")
    public ResponseEntity<ApiResponse<List<ScheduledMessageResponse>>> schedule(@Valid @RequestBody ScheduleMessageRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Message scheduled", scheduledMessageService.schedule(securityUtils.getCurrentCoachId(), request)));
    }

    @DeleteMapping("/scheduled/{id}")
    @Operation(summary = "Cancel a waiting message")
    public ResponseEntity<ApiResponse<Void>> cancel(@PathVariable UUID id) {
        scheduledMessageService.cancel(securityUtils.getCurrentCoachId(), id);
        return ResponseEntity.ok(ApiResponse.ok(null));
    }

    @GetMapping("/welcome")
    @Operation(summary = "Get my welcome series")
    public ResponseEntity<ApiResponse<WelcomeSeries>> welcome() {
        return ResponseEntity.ok(ApiResponse.ok(scheduledMessageService.welcomeSeries(securityUtils.getCurrentCoachId())));
    }

    @PutMapping("/welcome")
    @Operation(summary = "Save my welcome series",
            description = "Goes to clients who first sign in while it is on. Turning it off also cancels what is still waiting.")
    public ResponseEntity<ApiResponse<WelcomeSeries>> saveWelcome(@Valid @RequestBody WelcomeSeries series) {
        return ResponseEntity.ok(ApiResponse.ok(scheduledMessageService.saveWelcomeSeries(securityUtils.getCurrentCoachId(), series)));
    }
}
