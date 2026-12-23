package com.nutricoach.progress.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.time.LocalDate;

/** A client adding a photo of their own. It joins that day's progress entry, which is created if missing. */
public record ClientPhotoUploadRequest(
        @NotNull(message = "Date is required")
        LocalDate loggedDate,

        @NotNull(message = "photoType is required")
        @Pattern(regexp = "FRONT|SIDE|BACK", message = "photoType must be FRONT, SIDE, or BACK")
        String photoType,

        @NotBlank(message = "contentType is required")
        @Pattern(regexp = "image/(jpeg|png|webp)", message = "contentType must be image/jpeg, image/png, or image/webp")
        String contentType
) {}
