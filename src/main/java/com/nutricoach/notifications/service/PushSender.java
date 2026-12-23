package com.nutricoach.notifications.service;

import com.nutricoach.notifications.entity.PushDevice;

/** Delivers to one kind of device. Never throws. */
public interface PushSender {

    /** GONE means the device will never accept another one: uninstalled, or push switched off. */
    enum Result { SENT, GONE, FAILED }

    PushDevice.Kind kind();

    Result send(PushDevice device, PushMessage message);
}
