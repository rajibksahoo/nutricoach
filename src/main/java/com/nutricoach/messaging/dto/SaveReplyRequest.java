package com.nutricoach.messaging.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SaveReplyRequest(
        @NotBlank(message = "Write the reply")
        @Size(max = 2000, message = "A reply must be 2000 characters or fewer")
        String content
) {}
