package com.nutricoach.messaging.service;

import com.nutricoach.messaging.entity.Message.AttachmentType;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.Arrays;
import java.util.Optional;

/** The files chat accepts: what phones and browsers record, and can also play back. */
@Getter
@RequiredArgsConstructor
enum AttachmentFormat {
    JPEG(AttachmentType.IMAGE, "image/jpeg", ".jpg", 10),
    MP4(AttachmentType.VIDEO, "video/mp4", ".mp4", 100),
    MOV(AttachmentType.VIDEO, "video/quicktime", ".mov", 100),
    WEBM(AttachmentType.VIDEO, "video/webm", ".webm", 100),
    M4A(AttachmentType.AUDIO, "audio/mp4", ".m4a", 10),
    WEBA(AttachmentType.AUDIO, "audio/webm", ".weba", 10);

    private final AttachmentType type;
    private final String contentType;
    private final String extension;
    private final int maxMegabytes;

    static Optional<AttachmentFormat> ofContentType(String contentType) {
        return Arrays.stream(values()).filter(f -> f.contentType.equals(contentType)).findFirst();
    }

    static Optional<AttachmentFormat> ofKey(String key) {
        return Arrays.stream(values()).filter(f -> key.endsWith(f.extension)).findFirst();
    }
}
