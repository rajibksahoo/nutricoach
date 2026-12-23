package com.nutricoach.notifications.service;

import com.nutricoach.client.entity.Client;
import com.nutricoach.common.exception.NutriCoachException;
import com.nutricoach.notifications.entity.NotificationLog;
import com.nutricoach.notifications.repository.NotificationLogRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {

    private final WatiService watiService;
    private final PushService pushService;
    private final NotificationLogRepository notificationLogRepository;

    /**
     * Sends a client a WhatsApp template and persists a NotificationLog entry tracking the outcome.
     * The FAILED entry is kept even though the failure is rethrown, hence {@code noRollbackFor}.
     */
    @Transactional(noRollbackFor = NutriCoachException.class)
    public void sendWhatsApp(Client client, WhatsAppTemplate template, Map<String, String> params) {
        String phone = StringUtils.hasText(client.getWhatsappNumber())
                ? client.getWhatsappNumber()
                : client.getPhone();

        NotificationLog entry = NotificationLog.builder()
                .coachId(client.getCoachId())
                .clientId(client.getId())
                .channel(NotificationLog.Channel.WHATSAPP)
                .type(template.getType())
                .status(NotificationLog.Status.PENDING)
                .messageBody(template.render(params))
                .build();

        notificationLogRepository.save(entry);

        try {
            String externalId = watiService.sendTemplate(phone, template, params);
            entry.setStatus(NotificationLog.Status.SENT);
            entry.setExternalId(externalId);
            entry.setSentAt(Instant.now());
            notificationLogRepository.save(entry);
        } catch (Exception e) {
            entry.setStatus(NotificationLog.Status.FAILED);
            notificationLogRepository.save(entry);
            throw e;
        }
    }

    /** Tells a client something: by push if they have it on, otherwise on WhatsApp. */
    public void notifyClient(Client client, PushMessage push, WhatsAppTemplate template, Map<String, String> params) {
        if (!pushToClient(client, push, template.getType())) {
            sendWhatsApp(client, template, params);
        }
    }

    /** {@link #notifyClient} for when it must neither slow down nor fail what the coach is doing. */
    @Async
    public void notifyClientInBackground(Client client, PushMessage push, WhatsAppTemplate template,
                                         Map<String, String> params) {
        try {
            notifyClient(client, push, template, params);
        } catch (Exception e) {
            log.warn("Notification {} failed for client={}: {}", template, client.getId(), e.getMessage());
        }
    }

    /** @return false if the client has no working device with push on. Nothing was sent then. */
    public boolean pushToClient(Client client, PushMessage message, NotificationLog.Type type) {
        return logPush(pushService.send(client.getCoachId(), client.getId(), message), client, message, type);
    }

    /** Push to a coach about one of their clients. The log entry is kept under that client. */
    public boolean pushToCoach(Client about, PushMessage message, NotificationLog.Type type) {
        return logPush(pushService.send(about.getCoachId(), null, message), about, message, type);
    }

    private boolean logPush(boolean sent, Client client, PushMessage message, NotificationLog.Type type) {
        if (sent) {
            notificationLogRepository.save(NotificationLog.builder()
                    .coachId(client.getCoachId())
                    .clientId(client.getId())
                    .channel(NotificationLog.Channel.PUSH)
                    .type(type)
                    .status(NotificationLog.Status.SENT)
                    .messageBody(message.title())
                    .sentAt(Instant.now())
                    .build());
        }
        return sent;
    }
}
