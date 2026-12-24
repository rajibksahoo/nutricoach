package com.nutricoach.notifications.entity;

import com.nutricoach.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/** One browser or phone that asked for push notifications. */
@Entity
@Table(name = "push_devices")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PushDevice extends BaseEntity {

    @Column(name = "coach_id", nullable = false)
    private UUID coachId;

    /** Null when the device is the coach's own. */
    @Column(name = "client_id")
    private UUID clientId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Kind kind;

    /** The push service URL a browser gave us, or an Android phone's Firebase token. */
    @Column(nullable = false, length = 1000)
    private String address;

    /** The browser's public key and secret, base64url. Null for Android. */
    @Column(length = 100)
    private String p256dh;

    @Column(length = 50)
    private String auth;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    public enum Kind { WEB, ANDROID }
}
