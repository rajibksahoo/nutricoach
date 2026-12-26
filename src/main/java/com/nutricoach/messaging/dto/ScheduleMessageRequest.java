package com.nutricoach.messaging.dto;

import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/** One message to one or more clients, sent later. {@code {name}} in it becomes each client's first name. */
public record ScheduleMessageRequest(
        @NotEmpty(message = "Choose at least one client")
        @Size(max = 500, message = "Send to at most 500 clients at a time")
        Set<@NotNull UUID> clientIds,

        @NotBlank(message = "Write a message")
        @Size(max = 2000, message = "Message must be 2000 characters or fewer")
        String content,

        @NotNull(message = "Choose when to send it")
        @Future(message = "Choose a time that is still to come")
        Instant sendAt
) {}
