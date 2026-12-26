package com.nutricoach.messaging.repository;

import com.nutricoach.messaging.entity.ScheduledMessage;
import com.nutricoach.messaging.entity.ScheduledMessage.Source;
import com.nutricoach.messaging.entity.ScheduledMessage.Status;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ScheduledMessageRepository extends JpaRepository<ScheduledMessage, UUID> {

    /** What still waits, and what recently failed to go out. */
    @Query("""
            SELECT m FROM ScheduledMessage m WHERE m.coachId = :coachId
              AND (m.status = 'WAITING' OR (m.status = 'NOT_SENT' AND m.sendAt > :since)) ORDER BY m.sendAt
            """)
    List<ScheduledMessage> findOpen(@Param("coachId") UUID coachId, @Param("since") Instant since);

    Optional<ScheduledMessage> findByIdAndCoachId(UUID id, UUID coachId);

    /** Across all coaches. Only for the sender. */
    @Query("SELECT m.id FROM ScheduledMessage m WHERE m.status = 'WAITING' AND m.sendAt <= :now ORDER BY m.sendAt LIMIT 500")
    List<UUID> findDue(@Param("now") Instant now);

    /** Empty when it was sent or cancelled in the meantime, or another server is sending it. */
    @Query(value = "SELECT * FROM scheduled_messages WHERE id = :id AND status = 'WAITING' FOR UPDATE SKIP LOCKED", nativeQuery = true)
    Optional<ScheduledMessage> lockWaiting(@Param("id") UUID id);

    @Modifying
    @Query("UPDATE ScheduledMessage m SET m.status = 'CANCELLED', m.updatedAt = CURRENT_TIMESTAMP "
            + "WHERE m.coachId = :coachId AND m.source = :source AND m.status = 'WAITING'")
    void cancelWaiting(@Param("coachId") UUID coachId, @Param("source") Source source);
}
