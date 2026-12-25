package com.nutricoach.messaging.service;

import com.nutricoach.billing.service.SubscriptionGate;
import com.nutricoach.client.entity.Client;
import com.nutricoach.client.repository.ClientRepository;
import com.nutricoach.coach.repository.CoachRepository;
import com.nutricoach.messaging.dto.SendMessageRequest;
import com.nutricoach.messaging.entity.ScheduledMessage;
import com.nutricoach.messaging.entity.ScheduledMessage.Source;
import com.nutricoach.messaging.entity.ScheduledMessage.Status;
import com.nutricoach.messaging.repository.ScheduledMessageRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/** Every minute, puts the messages whose time has come into the clients' chats. */
@Slf4j
@Component
@RequiredArgsConstructor
public class ScheduledMessageSender {

    /** Later than this, a "good luck today" does more harm than good. */
    private static final Duration TOO_LATE = Duration.ofHours(24);

    private final ScheduledMessageRepository scheduledRepository;
    private final ClientRepository clientRepository;
    private final CoachRepository coachRepository;
    private final MessageService messageService;
    private final SubscriptionGate subscriptionGate;
    private final TransactionTemplate transaction;

    @Scheduled(cron = "${app.scheduled-messages.cron:0 * * * * *}")
    public void sendDue() {
        Instant now = Instant.now();
        for (UUID id : scheduledRepository.findDue(now)) {
            try {
                transaction.executeWithoutResult(tx -> send(id, now));
            } catch (Exception e) {
                // Not tried again: the message may be the reason, and it would be tried every minute.
                log.warn("ScheduledMessageSender: message {} failed: {}", id, e.getMessage());
                transaction.executeWithoutResult(tx -> scheduledRepository.lockWaiting(id)
                        .ifPresent(m -> finish(m, Status.NOT_SENT)));
            }
        }
    }

    /** The status and the chat message are saved together, so a message can never go out twice. */
    private void send(UUID id, Instant now) {
        ScheduledMessage message = scheduledRepository.lockWaiting(id).orElse(null);
        if (message == null) return;
        Client client = clientRepository.findByIdAndCoachIdAndDeletedAtIsNull(message.getClientId(), message.getCoachId()).orElse(null);
        if (client == null || (message.getSource() == Source.WELCOME && client.getStatus() == Client.Status.INACTIVE)) {
            finish(message, Status.CANCELLED);
        } else if (message.getSendAt().isBefore(now.minus(TOO_LATE))) {
            finish(message, Status.NOT_SENT);
        } else if (coachRepository.findById(message.getCoachId()).filter(subscriptionGate::hasAccess).isPresent()) {
            messageService.sendMessage(message.getCoachId(), message.getClientId(), new SendMessageRequest(
                    MessageService.personal(message.getContent(), client), null, null));
            finish(message, Status.SENT);
        }
        // Otherwise the coach's plan has lapsed. It keeps waiting, in case they renew within the day.
    }

    private void finish(ScheduledMessage message, Status status) {
        message.setStatus(status);
        scheduledRepository.save(message);
    }
}
