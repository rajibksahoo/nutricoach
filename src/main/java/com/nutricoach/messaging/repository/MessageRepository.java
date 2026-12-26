package com.nutricoach.messaging.repository;

import com.nutricoach.messaging.entity.Message;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Repository
public interface MessageRepository extends JpaRepository<Message, UUID> {

    /** All messages for a coach-client conversation, oldest first. */
    List<Message> findByCoachIdAndClientIdOrderByCreatedAtAsc(UUID coachId, UUID clientId);

    /** The same thread, only what arrived after a point in time. Lets an open chat poll cheaply. */
    List<Message> findByCoachIdAndClientIdAndCreatedAtAfterOrderByCreatedAtAsc(
            UUID coachId, UUID clientId, Instant after);

    /** The newest message of every conversation, in one query. */
    @Query(value = """
        SELECT DISTINCT ON (client_id) * FROM messages
        WHERE coach_id = :coachId
        ORDER BY client_id, created_at DESC
        """, nativeQuery = true)
    List<Message> findLatestPerClient(@Param("coachId") UUID coachId);

    /**
     * One row per conversation that has unread client messages — dashboard action queue and inbox.
     * Avoids a per-client count query.
     */
    @Query("""
        SELECT m.clientId AS clientId, COUNT(m) AS unreadCount, MAX(m.createdAt) AS lastMessageAt
        FROM Message m
        WHERE m.coachId = :coachId AND m.senderType = 'CLIENT' AND m.readAt IS NULL
        GROUP BY m.clientId
        """)
    List<UnreadConversation> findUnreadConversations(@Param("coachId") UUID coachId);

    /** Projection for {@link #findUnreadConversations}. */
    interface UnreadConversation {
        UUID getClientId();
        long getUnreadCount();
        Instant getLastMessageAt();
    }

    /** Newest messages across all of a coach's conversations — dashboard activity feed. */
    List<Message> findTop15ByCoachIdOrderByCreatedAtDesc(UUID coachId);

    /** Newest messages for one client — the client-detail Updates feed. */
    List<Message> findTop15ByCoachIdAndClientIdOrderByCreatedAtDesc(UUID coachId, UUID clientId);

    /**
     * Count unread coach messages (sent by coach, client has not opened them).
     * This is the signal that decides whether a ping is worth sending: a client sitting on unread
     * messages has already been pinged and has not come back.
     */
    @Query("""
        SELECT COUNT(m) FROM Message m
        WHERE m.coachId = :coachId AND m.clientId = :clientId
          AND m.senderType = 'COACH' AND m.readAt IS NULL
        """)
    long countUnreadCoachMessages(
            @Param("coachId") UUID coachId,
            @Param("clientId") UUID clientId);

    /** The clients sitting on unread coach messages, in one query: a message to many must not count per client. */
    @Query("""
        SELECT DISTINCT m.clientId FROM Message m
        WHERE m.coachId = :coachId AND m.senderType = 'COACH' AND m.readAt IS NULL
        """)
    Set<UUID> findClientsWithUnreadCoachMessages(@Param("coachId") UUID coachId);

    /** The same for the other direction: client messages the coach has not opened. */
    @Query("""
        SELECT COUNT(m) FROM Message m
        WHERE m.coachId = :coachId AND m.clientId = :clientId
          AND m.senderType = 'CLIENT' AND m.readAt IS NULL
        """)
    long countUnreadClientMessages(
            @Param("coachId") UUID coachId,
            @Param("clientId") UUID clientId);

    /** Mark all client messages in a conversation as read (called when coach opens the thread). */
    @Modifying
    @Query("""
        UPDATE Message m SET m.readAt = :now
        WHERE m.coachId = :coachId AND m.clientId = :clientId
          AND m.senderType = 'CLIENT' AND m.readAt IS NULL
        """)
    void markAllAsRead(
            @Param("coachId") UUID coachId,
            @Param("clientId") UUID clientId,
            @Param("now") Instant now);

    /** Mark all coach messages in a conversation as read (called when client opens the thread). */
    @Modifying
    @Query("""
        UPDATE Message m SET m.readAt = :now
        WHERE m.coachId = :coachId AND m.clientId = :clientId
          AND m.senderType = 'COACH' AND m.readAt IS NULL
        """)
    void markCoachMessagesAsRead(
            @Param("coachId") UUID coachId,
            @Param("clientId") UUID clientId,
            @Param("now") Instant now);

    @Query("SELECT DISTINCT m.clientId FROM Message m WHERE m.coachId = :coachId AND m.createdAt >= :since "
            + "AND m.senderType = com.nutricoach.messaging.entity.Message.SenderType.COACH")
    List<UUID> findClientsWrittenToSince(@Param("coachId") UUID coachId, @Param("since") Instant since);
}
