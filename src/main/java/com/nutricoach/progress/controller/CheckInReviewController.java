package com.nutricoach.progress.controller;

import com.nutricoach.common.response.ApiResponse;
import com.nutricoach.common.security.SecurityUtils;
import com.nutricoach.progress.dto.CheckInResponse;
import com.nutricoach.progress.dto.CheckInReviewResponse;
import com.nutricoach.progress.dto.CheckInToReviewResponse;
import com.nutricoach.progress.dto.ReplySuggestionResponse;
import com.nutricoach.progress.dto.ReviewCheckInRequest;
import com.nutricoach.progress.service.CheckInReviewService;
import com.nutricoach.progress.service.CheckInService;
import com.nutricoach.progress.service.ReplySuggestionService;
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
@RequestMapping("/api/v1/check-ins")
@RequiredArgsConstructor
@PreAuthorize("hasRole('COACH')")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Check-in review", description = "Check-ins clients sent, answered one after another")
public class CheckInReviewController {

    private final CheckInReviewService reviewService;
    private final CheckInService checkInService;
    private final ReplySuggestionService suggestionService;
    private final SecurityUtils securityUtils;

    @GetMapping("/to-review")
    @Operation(summary = "List check-ins waiting for me", description = "Sent by clients and not reviewed yet, longest waiting first")
    public ResponseEntity<ApiResponse<List<CheckInToReviewResponse>>> toReview() {
        return ResponseEntity.ok(ApiResponse.ok(reviewService.toReview(securityUtils.getCurrentCoachId())));
    }

    @GetMapping("/{checkInId}/review")
    @Operation(summary = "Get a check-in to review", description = "With weight, workouts and photos since the one before it")
    public ResponseEntity<ApiResponse<CheckInReviewResponse>> get(@PathVariable UUID checkInId) {
        return ResponseEntity.ok(ApiResponse.ok(reviewService.get(checkInId, securityUtils.getCurrentCoachId())));
    }

    @PostMapping("/{checkInId}/reply-suggestion")
    @Operation(summary = "Suggest a reply to a check-in",
            description = "AI points out what stands out and writes a draft. Nothing is sent to the client or stored. 50 a day.")
    public ResponseEntity<ApiResponse<ReplySuggestionResponse>> suggest(@PathVariable UUID checkInId) {
        return ResponseEntity.ok(ApiResponse.ok(suggestionService.suggest(checkInId, securityUtils.getCurrentCoachId())));
    }

    @PutMapping("/{checkInId}/review")
    @Operation(summary = "Finish reviewing a check-in",
            description = "The reply is optional; the client is told about one. Sending the same again changes nothing.")
    public ResponseEntity<ApiResponse<CheckInResponse>> review(
            @PathVariable UUID checkInId, @Valid @RequestBody ReviewCheckInRequest request) {
        return ResponseEntity.ok(ApiResponse.ok("Check-in reviewed",
                checkInService.review(checkInId, securityUtils.getCurrentCoachId(), request.reply())));
    }
}
