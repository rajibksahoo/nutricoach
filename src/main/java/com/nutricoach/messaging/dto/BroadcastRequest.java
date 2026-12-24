package com.nutricoach.messaging.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.Set;
import java.util.UUID;

/** One message to several clients. {@code {name}} in it becomes each client's first name. */
public record BroadcastRequest(
        @NotEmpty(message = "Choose at least one client")
        @Size(max = 500, message = "Send to at most 500 clients at a time")
        Set<@NotNull UUID> clientIds,

        @NotBlank(message = "Write a message")
        @Size(max = 2000, message = "Message must be 2000 characters or fewer")
        String content
) {}
