package com.nutricoach.notifications.service;

import com.nutricoach.notifications.entity.NotificationLog;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.Map;

/**
 * Every WhatsApp message we send. All of them start a conversation, and WhatsApp only allows that
 * with a template Meta has approved in advance.
 *
 * <p>The name and the {{variables}} must match the approved template exactly, so changing either
 * needs a new approval first. The body here is what we log and what was submitted for approval
 * (GO-LIVE 1.6); the text a client actually sees is the one held by WhatsApp.
 */
@Getter
@RequiredArgsConstructor
public enum WhatsAppTemplate {

    PORTAL_INVITE("nutricoach_portal_invite", NotificationLog.Type.PORTAL_INVITE,
            "Hi {{name}}! Your coach has set up your NutriCoach account. Sign in at {{link}} "
                    + "using this mobile number to see your plans and log progress."),

    MEAL_PLAN_SHARE("nutricoach_meal_plan_share", NotificationLog.Type.MEAL_PLAN_SHARE,
            "Hi {{name}}! Your coach has shared a new meal plan with you: {{plan}}. "
                    + "Sign in to NutriCoach to see it."),

    CHECK_IN_REMINDER("nutricoach_check_in_reminder", NotificationLog.Type.CHECK_IN_REMINDER,
            "Hi {{name}}! Your weekly check-in is due. Log it on NutriCoach so your coach can track your progress."),

    /** No message content: it would put health details in a preview on a possibly shared phone. */
    NEW_MESSAGE("nutricoach_new_message", NotificationLog.Type.NEW_MESSAGE,
            "Hi {{name}}! You have a new message from your coach on NutriCoach. Open {{link}} to read and reply."),

    FORM_REQUEST("nutricoach_form_request", NotificationLog.Type.FORM_REQUEST,
            "Hi {{name}}! Your coach has sent you a form to fill in on NutriCoach. Open {{link}} to answer it."),

    HABIT_REMINDER("nutricoach_habit_reminder", NotificationLog.Type.HABIT_REMINDER,
            "Hi {{name}}! You still have something to tick off on NutriCoach today. Open {{link}} to log it."),

    /** Sent before and after the due date, so it says neither "is" nor "was" due. */
    PAYMENT_REMINDER("nutricoach_payment_reminder", NotificationLog.Type.PAYMENT_REMINDER,
            "Hi {{name}}! A reminder about your coaching payment of {{amount}}, due {{date}}. "
                    + "Open {{link}} to see how to pay your coach.");

    private final String templateName;
    private final NotificationLog.Type type;
    private final String body;

    public String render(Map<String, String> params) {
        String text = body;
        for (var p : params.entrySet()) text = text.replace("{{" + p.getKey() + "}}", p.getValue());
        return text;
    }
}
