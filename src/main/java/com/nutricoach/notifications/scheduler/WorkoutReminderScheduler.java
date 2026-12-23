package com.nutricoach.notifications.scheduler;

import com.nutricoach.client.entity.Client;
import com.nutricoach.client.repository.ClientRepository;
import com.nutricoach.library.dto.ClientScheduledWorkoutResponse;
import com.nutricoach.library.service.PortalWorkoutService;
import com.nutricoach.notifications.entity.NotificationLog;
import com.nutricoach.notifications.repository.NotificationLogRepository;
import com.nutricoach.notifications.repository.PushDeviceRepository;
import com.nutricoach.notifications.repository.PushDeviceRepository.ClientWithPush;
import com.nutricoach.notifications.service.NotificationService;
import com.nutricoach.notifications.service.PushMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@Component
@Slf4j
@RequiredArgsConstructor
public class WorkoutReminderScheduler {

    private final PushDeviceRepository deviceRepository;
    private final ClientRepository clientRepository;
    private final PortalWorkoutService portalWorkoutService;
    private final NotificationLogRepository notificationLogRepository;
    private final NotificationService notificationService;

    /**
     * Runs daily at 07:00 AM IST. Reminds each client with a dated workout today that is not done yet.
     * Push only: training days are most days, and WhatsApp is paid per message.
     */
    @Scheduled(cron = "0 0 7 * * *", zone = "Asia/Kolkata")
    public void sendWorkoutReminders() {
        List<ClientWithPush> clients = deviceRepository.findClientsWithPush();
        int sent = 0;
        for (ClientWithPush c : clients) {
            try {
                if (remind(c.getCoachId(), c.getClientId())) sent++;
            } catch (Exception e) {
                log.warn("WorkoutReminderScheduler: failed for client={}: {}", c.getClientId(), e.getMessage());
            }
        }
        log.info("WorkoutReminderScheduler: {} reminder(s) sent, {} client(s) with push on", sent, clients.size());
    }

    private boolean remind(UUID coachId, UUID clientId) {
        Client client = clientRepository.findByIdAndCoachIdAndDeletedAtIsNull(clientId, coachId).orElse(null);
        // ONBOARDING counts: it is where every client starts, and coaches often leave them there.
        if (client == null || (client.getStatus() != Client.Status.ACTIVE
                && client.getStatus() != Client.Status.ONBOARDING)) return false;

        List<String> open = portalWorkoutService.listToday(clientId, coachId).stream()
                .filter(w -> !w.completed()).map(ClientScheduledWorkoutResponse::workoutName).toList();
        if (open.isEmpty() || notificationLogRepository.wasSentSince(coachId, clientId,
                NotificationLog.Type.WORKOUT_REMINDER, Instant.now().minus(20, ChronoUnit.HOURS))) return false;

        return notificationService.pushToClient(client, PushMessage.workoutToday(open.getFirst(), open.size() - 1),
                NotificationLog.Type.WORKOUT_REMINDER);
    }
}
