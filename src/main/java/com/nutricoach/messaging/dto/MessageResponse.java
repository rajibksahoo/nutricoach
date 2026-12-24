package com.nutricoach.messaging.dto;

import com.nutricoach.messaging.entity.Message;

import java.time.Instant;
import java.util.UUID;

public record MessageResponse(
        UUID id,
        UUID clientId,
        Message.SenderType senderType,
        String content,
        boolean read,
        Instant sentAt,
        Attachment attachment
) {
    /** The link works for 60 minutes. {@code seconds} is only known for voice notes. */
    public record Attachment(Message.AttachmentType type, String url, Integer seconds) {}
}
