package com.nutricoach.ai.controller;

import com.nutricoach.ai.dto.DraftProgramRequest;
import com.nutricoach.ai.dto.ProgramDraftJobResponse;
import com.nutricoach.ai.dto.SavedProgramResponse;
import com.nutricoach.ai.service.AiProgramService;
import com.nutricoach.common.response.ApiResponse;
import com.nutricoach.common.security.SecurityUtils;
import com.nutricoach.library.dto.ProgramDraft;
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
@RequestMapping("/api/v1/ai/programs")
@RequiredArgsConstructor
@PreAuthorize("hasRole('COACH')")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "AI programs", description = "Turn a coach's text into a program to correct")
public class AiProgramController {

    private final AiProgramService programService;
    private final SecurityUtils securityUtils;

    @PostMapping
    @Operation(summary = "Write a program from text",
            description = "Starts the work and returns at once. Poll GET /api/v1/ai/programs/{jobId} for the draft. 10 a day.")
    public ResponseEntity<ApiResponse<ProgramDraftJobResponse>> start(@Valid @RequestBody DraftProgramRequest request) {
        UUID coachId = securityUtils.getCurrentCoachId();
        ProgramDraftJobResponse job = programService.start(coachId);
        programService.write(job.jobId(), coachId, request.text()); // @Async, so it returns immediately
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok("Writing your program", job));
    }

    @GetMapping("/{jobId}")
    @Operation(summary = "Get a program draft", description = "The draft is there once the status is COMPLETED")
    public ResponseEntity<ApiResponse<ProgramDraftJobResponse>> get(@PathVariable UUID jobId) {
        return ResponseEntity.ok(ApiResponse.ok(programService.get(jobId, securityUtils.getCurrentCoachId())));
    }

    @PostMapping("/{jobId}/program")
    @Operation(summary = "Save a corrected draft as a program",
            description = "Adds its workouts, and the exercises marked as new, to the library. Saving twice gives the same program.")
    public ResponseEntity<ApiResponse<SavedProgramResponse>> save(@PathVariable UUID jobId, @Valid @RequestBody ProgramDraft draft) {
        UUID programId = programService.save(jobId, securityUtils.getCurrentCoachId(), draft);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok("Program created", new SavedProgramResponse(programId)));
    }
}
