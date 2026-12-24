package com.nutricoach.messaging.service;

import com.nutricoach.common.exception.NutriCoachException;
import com.nutricoach.messaging.dto.AttachmentUploadResponse;
import com.nutricoach.messaging.dto.MessageResponse;
import com.nutricoach.messaging.dto.StartAttachmentRequest;
import com.nutricoach.messaging.entity.Message;
import com.nutricoach.progress.service.S3Service;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.UUID;
import java.util.regex.Pattern;

/** Files sent in chat. They go straight to storage; a message then points at one by its key. */
@Service
@RequiredArgsConstructor
class MessageAttachments {

    private static final Pattern FILE_NAME = Pattern.compile("[0-9a-f-]{36}\\.[a-z0-9]+");

    private final S3Service s3Service;

    AttachmentUploadResponse startUpload(UUID coachId, UUID clientId, StartAttachmentRequest request) {
        AttachmentFormat format = AttachmentFormat.ofContentType(request.contentType())
                .orElseThrow(() -> NutriCoachException.badRequest(
                        "This kind of file can't be sent. Use a photo, an MP4, MOV or WebM video, or a voice note."));
        if (request.sizeBytes() > format.getMaxMegabytes() * 1024L * 1024L) {
            throw NutriCoachException.badRequest(
                    "This file is too big. The limit is " + format.getMaxMegabytes() + " MB.");
        }
        S3Service.PresignedUploadResult upload = s3Service.presignUpload(
                folder(coachId, clientId) + UUID.randomUUID() + format.getExtension(),
                request.contentType(), request.sizeBytes());
        return new AttachmentUploadResponse(upload.s3Key(), upload.uploadUrl());
    }

    /**
     * Points the message at an uploaded file. The key comes from the caller, so it must sit in this very
     * chat's folder: we sign a link to whatever it names, and other chats are in the same bucket.
     */
    void attach(Message message, String key, Integer seconds) {
        String folder = folder(message.getCoachId(), message.getClientId());
        AttachmentFormat format = AttachmentFormat.ofKey(key)
                .filter(f -> key.startsWith(folder) && FILE_NAME.matcher(key.substring(folder.length())).matches())
                .orElseThrow(() -> NutriCoachException.badRequest("Unknown attachment"));
        message.setAttachmentKey(key);
        message.setAttachmentType(format.getType());
        message.setAttachmentSeconds(format.getType() == Message.AttachmentType.AUDIO ? seconds : null);
    }

    /** Null for a text message. */
    MessageResponse.Attachment toResponse(Message message) {
        return message.getAttachmentKey() == null ? null : new MessageResponse.Attachment(
                message.getAttachmentType(),
                s3Service.presignDownload(message.getAttachmentKey()),
                message.getAttachmentSeconds());
    }

    private static String folder(UUID coachId, UUID clientId) {
        return "chat/%s/%s/".formatted(coachId, clientId);
    }
}
