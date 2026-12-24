package com.nutricoach.messaging.controller;

import com.nutricoach.common.response.ApiResponse;
import com.nutricoach.common.security.SecurityUtils;
import com.nutricoach.messaging.dto.SaveReplyRequest;
import com.nutricoach.messaging.dto.SavedReplyResponse;
import com.nutricoach.messaging.service.SavedReplyService;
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
@RequestMapping("/api/v1/saved-replies")
@RequiredArgsConstructor
@PreAuthorize("hasRole('COACH')")
@Tag(name = "Saved replies", description = "Answers the coach sends often")
@SecurityRequirement(name = "bearerAuth")
public class SavedReplyController {

    private final SavedReplyService savedReplyService;
    private final SecurityUtils securityUtils;

    @GetMapping
    @Operation(summary = "List my saved replies", description = "Newest first")
    public ResponseEntity<ApiResponse<List<SavedReplyResponse>>> listReplies() {
        return ResponseEntity.ok(ApiResponse.ok(savedReplyService.list(securityUtils.getCurrentCoachId())));
    }

    @PostMapping
    @Operation(summary = "Save a reply")
    public ResponseEntity<ApiResponse<SavedReplyResponse>> createReply(@Valid @RequestBody SaveReplyRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok("Reply saved",
                savedReplyService.create(securityUtils.getCurrentCoachId(), request)));
    }

    @PutMapping("/{replyId}")
    @Operation(summary = "Change a saved reply")
    public ResponseEntity<ApiResponse<SavedReplyResponse>> updateReply(
            @PathVariable UUID replyId, @Valid @RequestBody SaveReplyRequest request) {
        return ResponseEntity.ok(ApiResponse.ok("Reply saved",
                savedReplyService.update(replyId, securityUtils.getCurrentCoachId(), request)));
    }

    @DeleteMapping("/{replyId}")
    @Operation(summary = "Remove a saved reply")
    public ResponseEntity<ApiResponse<Void>> deleteReply(@PathVariable UUID replyId) {
        savedReplyService.delete(replyId, securityUtils.getCurrentCoachId());
        return ResponseEntity.ok(ApiResponse.ok("Reply removed", null));
    }
}
