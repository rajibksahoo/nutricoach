package com.nutricoach.messaging.dto;

import com.nutricoach.messaging.entity.ScheduledMessage;

import java.time.Instant;
import java.util.UUID;

public record ScheduledMessageResponse(
        UUID id,
        UUID clientId,
        String clientName,
        String content,
        Instant sendAt,
        ScheduledMessage.Source source,
        /** WAITING, or NOT_SENT when it could not go out in time. */
        ScheduledMessage.Status status) {}
