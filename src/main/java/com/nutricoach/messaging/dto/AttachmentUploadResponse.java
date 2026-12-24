package com.nutricoach.messaging.dto;

/** PUT the file to {@code uploadUrl}, then send a message with {@code attachmentKey}. */
public record AttachmentUploadResponse(String attachmentKey, String uploadUrl) {}
