package com.nutricoach.notifications.scheduler;

import com.nutricoach.client.entity.Client;
import com.nutricoach.client.repository.ClientRepository;
import com.nutricoach.habits.entity.ClientTask;
import com.nutricoach.habits.entity.ClientTaskLog;
import com.nutricoach.habits.repository.ClientTaskLogRepository;
import com.nutricoach.habits.repository.ClientTaskRepository;
import com.nutricoach.notifications.entity.NotificationLog;
import com.nutricoach.notifications.repository.NotificationLogRepository;
import com.nutricoach.notifications.service.NotificationService;
import com.nutricoach.notifications.service.PortalLinks;
import com.nutricoach.notifications.service.PushMessage;
import com.nutricoach.notifications.service.WhatsAppTemplate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Component
@Slf4j
@RequiredArgsConstructor
public class HabitReminderScheduler {

    private final ClientTaskRepository taskRepository;
    private final ClientTaskLogRepository logRepository;
    private final ClientRepository clientRepository;
    private final NotificationLogRepository notificationLogRepository;
    private final NotificationService notificationService;
    private final PortalLinks portalLinks;

    /**
     * Runs daily at 07:00 PM IST. Sends each ACTIVE client at most one message, and only
     * if something their coach switched reminders on for is still open today.
     */
    @Scheduled(cron = "0 0 19 * * *", zone = "Asia/Kolkata")
    public void sendHabitReminders() {
        Map<UUID, List<ClientTask>> byClient = taskRepository.findByRemindTrueAndClientIdIsNotNullAndDeletedAtIsNull()
                .stream().collect(Collectors.groupingBy(ClientTask::getClientId));
        int sent = 0;
        for (var entry : byClient.entrySet()) {
            try {
                if (remind(entry.getKey(), entry.getValue())) sent++;
            } catch (Exception e) {
                log.warn("HabitReminderScheduler: failed for client={}: {}", entry.getKey(), e.getMessage());
            }
        }
        log.info("HabitReminderScheduler: {} reminder(s) sent, {} client(s) with reminders on", sent, byClient.size());
    }

    private boolean remind(UUID clientId, List<ClientTask> tasks) {
        UUID coachId = tasks.getFirst().getCoachId();
        Client client = clientRepository.findByIdAndCoachIdAndDeletedAtIsNull(clientId, coachId).orElse(null);
        if (client == null || client.getStatus() != Client.Status.ACTIVE || !hasOpen(coachId, tasks)) return false;
        if (notificationLogRepository.wasSentSince(coachId, clientId, NotificationLog.Type.HABIT_REMINDER,
                Instant.now().minus(20, ChronoUnit.HOURS))) return false;
        notificationService.notifyClient(client, PushMessage.HABITS, WhatsAppTemplate.HABIT_REMINDER,
                Map.of("name", client.getName(), "link", portalLinks.to("/portal/home")));
        return true;
    }

    /** A habit is open until reached today; a task from its due date until it is done. */
    private boolean hasOpen(UUID coachId, List<ClientTask> tasks) {
        LocalDate today = LocalDate.now();
        return tasks.stream().anyMatch(task -> {
            boolean habit = task.getKind() == ClientTask.Kind.HABIT;
            if (!habit && task.getDueDate() != null && task.getDueDate().isAfter(today)) return false;
            return logRepository.findByCoachIdAndTaskId(coachId, task.getId()).stream()
                    .filter(l -> !habit || l.getLogDate().equals(today))
                    .noneMatch(ClientTaskLog::isDone);
        });
    }
}
