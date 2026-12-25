package com.nutricoach.progress.service;

import com.nutricoach.client.entity.Client;
import com.nutricoach.notifications.entity.NotificationLog;
import com.nutricoach.notifications.service.NotificationService;
import com.nutricoach.notifications.service.PushMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Tells a coach that a check-in arrived, and a client that it was answered. Push only: the dashboard
 * and the portal show both, and WhatsApp needs an approved template first.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CheckInNotifier {

    private final NotificationService notificationService;

    @Async
    public void tellCoachInBackground(Client client) {
        try {
            notificationService.pushToCoach(client, PushMessage.checkInSent(client.getId(), client.getName()),
                    NotificationLog.Type.CHECK_IN_SENT);
        } catch (Exception e) {
            log.warn("CheckInNotifier: coach alert failed for client={}: {}", client.getId(), e.getMessage());
        }
    }

    @Async
    public void tellClientInBackground(Client client, UUID checkInId) {
        try {
            notificationService.pushToClient(client, PushMessage.checkInReply(checkInId),
                    NotificationLog.Type.CHECK_IN_REPLY);
        } catch (Exception e) {
            log.warn("CheckInNotifier: reply alert failed for client={}: {}", client.getId(), e.getMessage());
        }
    }
}
