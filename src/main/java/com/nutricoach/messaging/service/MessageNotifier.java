package com.nutricoach.messaging.service;

import com.nutricoach.client.entity.Client;
import com.nutricoach.client.repository.ClientRepository;
import com.nutricoach.notifications.entity.NotificationLog;
import com.nutricoach.notifications.repository.NotificationLogRepository;
import com.nutricoach.notifications.service.NotificationService;
import com.nutricoach.notifications.service.PortalLinks;
import com.nutricoach.notifications.service.PushMessage;
import com.nutricoach.notifications.service.WhatsAppTemplate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Tells the other side when an in-app message arrives: a client by push or
 * WhatsApp, a coach by push.
 *
 * <p>Without this the messaging feature is write-only in practice: one side
 * types, the other never learns anything arrived, and both conclude the product
 * does not work.
 *
 * <p>A separate bean on purpose — {@code @Async} is proxy-based, so calling an
 * async method on {@code this} from {@link MessageService} would silently run
 * inline and put a third-party HTTP call on the coach's request thread.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MessageNotifier {

    /** A thread someone is ignoring still earns one fresh nudge a day. */
    private static final long QUIET_PERIOD_SECONDS = 24 * 60 * 60;

    private final ClientRepository clientRepository;
    private final NotificationService notificationService;
    private final NotificationLogRepository notificationLogRepository;

    private final PortalLinks portalLinks;

    /**
     * Notifies the client, unless doing so would be noise.
     *
     * <p>Runs off the request thread and never throws: a WATI outage must not
     * fail the coach's send, and the message is already persisted by the time
     * this runs. A failure is logged and the {@code NotificationLog} row carries
     * the FAILED status.
     *
     * @param hadUnreadBefore whether the client was already sitting on unread
     *                        coach messages when this one was sent. Computed by
     *                        the caller <em>before</em> the save, because after it
     *                        the new message is itself unread.
     */
    @Async
    public void notifyClient(UUID coachId, UUID clientId, boolean hadUnreadBefore) {
        try {
            if (!shouldNotify(coachId, clientId, NotificationLog.Type.NEW_MESSAGE, hadUnreadBefore)) {
                return;
            }

            Client client = clientRepository.findByIdAndCoachIdAndDeletedAtIsNull(clientId, coachId)
                    .orElse(null);
            if (client == null) {
                return;
            }

            notificationService.notifyClient(client, PushMessage.FROM_COACH, WhatsAppTemplate.NEW_MESSAGE,
                    Map.of("name", client.getName(), "link", portalLinks.to("/portal/chat")));

        } catch (Exception e) {
            // Deliberately swallowed. The coach's message is sent either way, and
            // there is no user-facing surface on this thread to report into.
            log.warn("MessageNotifier: ping failed for client={}: {}", clientId, e.getMessage());
        }
    }

    /** Tells the coach a client wrote. Push only: a coach who has not turned it on sees the unread badge. */
    @Async
    public void notifyCoach(UUID coachId, UUID clientId, boolean hadUnreadBefore) {
        try {
            if (!shouldNotify(coachId, clientId, NotificationLog.Type.CLIENT_MESSAGE, hadUnreadBefore)) {
                return;
            }
            clientRepository.findByIdAndCoachIdAndDeletedAtIsNull(clientId, coachId).ifPresent(client ->
                    notificationService.pushToCoach(client, PushMessage.fromClient(clientId, client.getName()),
                            NotificationLog.Type.CLIENT_MESSAGE));
        } catch (Exception e) {
            log.warn("MessageNotifier: coach ping failed for client={}: {}", clientId, e.getMessage());
        }
    }

    /**
     * One ping per thread the reader has caught up on, rather than one per
     * message — a coach typing four lines in a row should not buzz a phone four
     * times, and WATI bills per message.
     */
    private boolean shouldNotify(UUID coachId, UUID clientId, NotificationLog.Type type, boolean hadUnreadBefore) {
        if (!hadUnreadBefore) {
            return true;
        }
        // Already sitting on unread messages: stay quiet, unless the last ping is
        // old enough that this thread has gone cold.
        return !notificationLogRepository.wasSentSince(
                coachId, clientId, type,
                Instant.now().minusSeconds(QUIET_PERIOD_SECONDS));
    }
}
