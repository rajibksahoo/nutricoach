package com.nutricoach.messaging.entity;

import com.nutricoach.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "messages")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Message extends BaseEntity {

    @Column(name = "coach_id", nullable = false)
    private UUID coachId;

    @Column(name = "client_id", nullable = false)
    private UUID clientId;

    @Enumerated(EnumType.STRING)
    @Column(name = "sender_type", nullable = false, length = 10)
    private SenderType senderType;

    /** Empty, never null, for an attachment without a caption. */
    @Column(nullable = false, columnDefinition = "text")
    private String content;

    /** Where the photo, video or voice note is stored. Null for a text message. */
    @Column(name = "attachment_key", length = 300)
    private String attachmentKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "attachment_type", length = 10)
    private AttachmentType attachmentType;

    /** Length of a voice note. */
    @Column(name = "attachment_seconds")
    private Integer attachmentSeconds;

    @Column(name = "read_at")
    private Instant readAt;

    /** One line for lists: the text, or what was sent when there is none. */
    public String preview() {
        return content.isEmpty() && attachmentType != null ? attachmentType.label : content;
    }

    public enum SenderType { COACH, CLIENT }

    @RequiredArgsConstructor
    public enum AttachmentType {
        IMAGE("Photo"), VIDEO("Video"), AUDIO("Voice note");

        private final String label;
    }
}
