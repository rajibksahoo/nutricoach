package com.nutricoach.notifications.service;

import java.time.Duration;
import java.util.UUID;

/**
 * What a push notification says and opens. Never what someone wrote or logged: it shows on a lock
 * screen, and phones are shared.
 *
 * @param path where tapping it goes, as a web app path. The Android app maps it to a screen
 * @param tag  a newer notification with the same tag replaces the older one
 * @param ttl  how long a push service keeps it for a phone that is off. A reminder is no use tomorrow
 */
public record PushMessage(String title, String body, String path, String tag, Duration ttl) {

    public static final PushMessage FROM_COACH = new PushMessage(
            "New message from your coach", "Tap to read and reply.", "/portal/chat", "chat", Duration.ofDays(1));

    public static final PushMessage CHECK_IN = new PushMessage(
            "Your check-in is due", "Log it so your coach can track your progress.",
            "/portal/check-ins", "check-in", Duration.ofHours(12));

    public static final PushMessage HABITS = new PushMessage(
            "Still open today", "You have something left to tick off.", "/portal/home", "habits", Duration.ofHours(4));

    public static final PushMessage FORM = new PushMessage(
            "A form from your coach", "Tap to fill it in.", "/portal/home", "form", Duration.ofDays(1));

    public static PushMessage fromClient(UUID clientId, String clientName) {
        return new PushMessage("New message from " + clientName, "Tap to read and reply.",
                "/messages?client=" + clientId, "chat-" + clientId, Duration.ofDays(1));
    }

    public static PushMessage workoutToday(String workoutName, int others) {
        String body = others == 0 ? workoutName : workoutName + " and " + others + " more";
        return new PushMessage("Today's workout", body, "/portal/workouts", "workout", Duration.ofHours(12));
    }

    public static PushMessage payment(String dueDate, boolean late) {
        return new PushMessage("Your coaching payment", (late ? "It was due on " : "Due on ") + dueDate
                + ". Tap to see how to pay.", "/portal/payments", "payment", Duration.ofHours(12));
    }

    public static PushMessage checkInSent(UUID clientId, String clientName) {
        return new PushMessage(clientName + " sent a check-in", "Tap to review it.",
                "/check-ins?client=" + clientId, "check-in-" + clientId, Duration.ofDays(1));
    }

    /** The path differs from {@link #CHECK_IN}, which asks for a new one: the Android app opens another screen. */
    public static PushMessage checkInReply(UUID checkInId) {
        return new PushMessage("Your coach replied to your check-in", "Tap to read it.",
                "/portal/check-ins?reply=" + checkInId, "check-in-reply", Duration.ofDays(1));
    }

    public static PushMessage paymentReported(UUID clientId, String clientName) {
        return new PushMessage(clientName + " says they've paid", "Check that it arrived, then mark it as paid.",
                "/clients/" + clientId + "?tab=payments", "payment-" + clientId, Duration.ofDays(1));
    }
}
