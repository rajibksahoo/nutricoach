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

    /** For messages that must neither slow down nor fail what the coach is doing. */
    @Async
    public void sendWhatsAppInBackground(Client client, WhatsAppTemplate template, Map<String, String> params) {
        try {
            sendWhatsApp(client, template, params);
        } catch (Exception e) {
            log.warn("WhatsApp {} failed for client={}: {}", template, client.getId(), e.getMessage());
        }
    }
}
