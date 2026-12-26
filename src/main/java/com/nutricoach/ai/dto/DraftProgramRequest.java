package com.nutricoach.ai.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** @param text what the coach wants, or a plan they already have */
public record DraftProgramRequest(@NotBlank @Size(min = 10, max = 15_000) String text) {}
