package com.nutricoach.ai.dto;

import com.nutricoach.ai.entity.AiJob;
import com.nutricoach.library.dto.ProgramDraft;

import java.util.UUID;

/**
 * @param error     what to tell the coach when it failed
 * @param draft     null until it is ready
 * @param programId set once the draft was saved as a program
 */
public record ProgramDraftJobResponse(UUID jobId, AiJob.Status status, String error, ProgramDraft draft, UUID programId) {}
