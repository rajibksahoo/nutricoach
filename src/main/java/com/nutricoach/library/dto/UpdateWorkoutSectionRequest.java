package com.nutricoach.library.dto;

import com.nutricoach.library.entity.WorkoutSection;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/** A missing field is left as it is. Zero clears {@code rounds} and {@code durationSeconds}. */
public record UpdateWorkoutSectionRequest(
        @Size(max = 150) String name,
        WorkoutSection.Type sectionType,
        String description,
        WorkoutSection.Format format,
        @Min(0) @Max(50) Integer rounds,
        @Min(0) @Max(7200) Integer durationSeconds) {}
