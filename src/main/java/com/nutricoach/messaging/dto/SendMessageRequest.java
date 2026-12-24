package com.nutricoach.messaging.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** Text, an attachment, or both. The key comes from starting an upload. */
public record SendMessageRequest(
        @Size(max = 2000, message = "Message must be 2000 characters or fewer")
        String content,

        @Size(max = 300, message = "attachmentKey is too long")
        String attachmentKey,

        @Positive(message = "attachmentSeconds must be positive")
        @Max(value = 3600, message = "attachmentSeconds must be 3600 or fewer")
        Integer attachmentSeconds
) {}
