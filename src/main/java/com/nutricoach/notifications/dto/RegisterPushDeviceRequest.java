package com.nutricoach.notifications.dto;

import com.nutricoach.notifications.entity.PushDevice;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** A browser sends the three values of its push subscription; Android only its Firebase token. */
public record RegisterPushDeviceRequest(
        @NotNull PushDevice.Kind kind,
        @NotBlank @Size(max = 1000) String address,
        @Size(max = 100) String p256dh,
        @Size(max = 50) String auth) {}
