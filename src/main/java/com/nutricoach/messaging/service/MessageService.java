package com.nutricoach.messaging.service;

import com.nutricoach.client.entity.Client;
import com.nutricoach.client.repository.ClientRepository;
import com.nutricoach.common.exception.NutriCoachException;
import com.nutricoach.messaging.dto.AttachmentUploadResponse;
import com.nutricoach.messaging.dto.BroadcastRequest;
import com.nutricoach.messaging.dto.BroadcastResponse;
import com.nutricoach.messaging.dto.ConversationSummaryResponse;
import com.nutricoach.messaging.dto.MessageResponse;
import com.nutricoach.messaging.dto.SendMessageRequest;
import com.nutricoach.messaging.dto.StartAttachmentRequest;
import com.nutricoach.messaging.entity.Message;
import com.nutricoach.messaging.mapper.MessageMapper;
import com.nutricoach.messaging.repository.MessageRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class MessageService {

    private final MessageRepository messageRepository;
    private final ClientRepository clientRepository;
    private final MessageMapper messageMapper;
    private final MessageNotifier messageNotifier;
    private final MessageAttachments attachments;

    /** Returns all clients for a coach as conversations, sorted by most recent message (clients with no messages appear last). */
    @Transactional(readOnly = true)
    public List<ConversationSummaryResponse> getConversations(UUID coachId) {
        // Open inboxes poll this, so it is three queries however many clients there are.
        Map<UUID, Message> latest = messageRepository.findLatestPerClient(coachId).stream()
                .collect(Collectors.toMap(Message::getClientId, Function.identity()));
        Map<UUID, Long> unread = messageRepository.findUnreadConversations(coachId).stream()
                .collect(Collectors.toMap(MessageRepository.UnreadConversation::getClientId,
                        MessageRepository.UnreadConversation::getUnreadCount));

        return clientRepository.findByCoachIdAndDeletedAtIsNull(coachId).stream()
                .map(client -> toSummary(client, Optional.ofNullable(latest.get(client.getId())),
                        unread.getOrDefault(client.getId(), 0L)))
                .sorted(Comparator.comparing(
                        ConversationSummaryResponse::lastMessageAt,
                        Comparator.nullsLast(Comparator.reverseOrder())
                ))
                .toList();
    }

    /** Returns all messages for a specific coach-client conversation (oldest first). */
    @Transactional
    public List<MessageResponse> getMessages(UUID coachId, UUID clientId) {
        validateClientBelongsToCoach(clientId, coachId);
        // Mark all inbound client messages as read when coach opens the thread
        messageRepository.markAllAsRead(coachId, clientId, Instant.now());
        return messageRepository.findByCoachIdAndClientIdOrderByCreatedAtAsc(coachId, clientId)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    /** Sends a message from the coach to a client, and tells them it arrived. */
    @Transactional
    public MessageResponse sendMessage(UUID coachId, UUID clientId, SendMessageRequest request) {
        validateClientBelongsToCoach(clientId, coachId);

        // Read before the save: afterwards the new message is itself unread, so
        // the count can no longer tell us whether the client was already behind.
        boolean hadUnreadBefore = messageRepository.countUnreadCoachMessages(coachId, clientId) > 0;

        MessageResponse response = save(coachId, clientId, Message.SenderType.COACH, request);

        // Async and self-contained: in-app messaging is useless if the client is
        // never told, but a push or WhatsApp outage must not fail the coach's send.
        messageNotifier.notifyClient(coachId, clientId, hadUnreadBefore);

        return response;
    }

    /**
     * Sends one message to several clients, each in their own chat: nobody sees who else got it.
     * All of them or none, so a coach never has to work out who was missed.
     */
    @Transactional
    public BroadcastResponse broadcast(UUID coachId, BroadcastRequest request) {
        List<Client> clients = clientRepository.findByCoachIdAndDeletedAtIsNull(coachId).stream()
                .filter(client -> request.clientIds().contains(client.getId()))
                .toList();
        if (clients.size() != request.clientIds().size()) {
            throw NutriCoachException.notFound("Client not found");
        }
        Set<UUID> hadUnreadBefore = messageRepository.findClientsWithUnreadCoachMessages(coachId);

        String content = request.content().strip();
        messageRepository.saveAll(clients.stream()
                .map(client -> Message.builder()
                        .coachId(coachId)
                        .clientId(client.getId())
                        .senderType(Message.SenderType.COACH)
                        .content(personal(content, client))
                        .build())
                .toList());

        clients.forEach(client ->
                messageNotifier.notifyClient(coachId, client.getId(), hadUnreadBefore.contains(client.getId())));
        return new BroadcastResponse(clients.size());
    }

    /**
     * Client opens their thread: fetch messages + mark coach's messages as read.
     *
     * @param after only messages sent later than this, or null for the whole thread
     */
    @Transactional
    public List<MessageResponse> getMessagesForClient(UUID clientId, UUID coachId, Instant after) {
        messageRepository.markCoachMessagesAsRead(coachId, clientId, Instant.now());
        List<Message> messages = after == null
                ? messageRepository.findByCoachIdAndClientIdOrderByCreatedAtAsc(coachId, clientId)
                : messageRepository.findByCoachIdAndClientIdAndCreatedAtAfterOrderByCreatedAtAsc(coachId, clientId, after);
        return messages.stream()
                .map(this::toResponse)
                .toList();
    }

    /** Client sends a message to their coach, who is told it arrived. */
    @Transactional
    public MessageResponse sendMessageFromClient(UUID clientId, UUID coachId, SendMessageRequest request) {
        boolean hadUnreadBefore = messageRepository.countUnreadClientMessages(coachId, clientId) > 0;
        MessageResponse response = save(coachId, clientId, Message.SenderType.CLIENT, request);
        messageNotifier.notifyCoach(coachId, clientId, hadUnreadBefore);
        return response;
    }

    /** The first step of sending a file from the coach: where to upload it. */
    @Transactional(readOnly = true)
    public AttachmentUploadResponse startAttachment(UUID coachId, UUID clientId, StartAttachmentRequest request) {
        validateClientBelongsToCoach(clientId, coachId);
        return attachments.startUpload(coachId, clientId, request);
    }

    /** The same for the client, whose own token already says who both sides are. */
    public AttachmentUploadResponse startAttachmentFromClient(UUID clientId, UUID coachId, StartAttachmentRequest request) {
        return attachments.startUpload(coachId, clientId, request);
    }

    // ── private helpers ───────────────────────────────────────────────────────

    private MessageResponse save(UUID coachId, UUID clientId, Message.SenderType sender, SendMessageRequest request) {
        Message message = Message.builder()
                .coachId(coachId)
                .clientId(clientId)
                .senderType(sender)
                .content(request.content() == null ? "" : request.content().trim())
                .build();
        if (request.attachmentKey() != null) {
            attachments.attach(message, request.attachmentKey(), request.attachmentSeconds());
        } else if (message.getContent().isEmpty()) {
            throw NutriCoachException.badRequest("Write a message or attach a file");
        }
        return toResponse(messageRepository.save(message));
    }

    /** {@code {name}} becomes the client's first name. */
    static String personal(String content, Client client) {
        return content.replace("{name}", client.getName().strip().split("\\s+")[0]);
    }

    private MessageResponse toResponse(Message message) {
        return messageMapper.toResponse(message, attachments.toResponse(message));
    }

    private ConversationSummaryResponse toSummary(Client client, Optional<Message> latest, long unread) {
        return new ConversationSummaryResponse(
                client.getId(),
                client.getName(),
                client.getPhone(),
                latest.map(Message::preview).orElse(null),
                latest.map(Message::getSenderType).orElse(null),
                latest.map(Message::getCreatedAt).orElse(null),
                unread
        );
    }

    private void validateClientBelongsToCoach(UUID clientId, UUID coachId) {
        clientRepository.findByIdAndCoachIdAndDeletedAtIsNull(clientId, coachId)
                .orElseThrow(() -> NutriCoachException.notFound("Client not found"));
    }
}
