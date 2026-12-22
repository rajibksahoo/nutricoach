package com.nutricoach.notifications.repository;

import com.nutricoach.notifications.entity.NotificationLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface NotificationLogRepository extends JpaRepository<NotificationLog, UUID> {

    List<NotificationLog> findByCoachIdAndClientIdOrderByCreatedAtDesc(UUID coachId, UUID clientId);

    List<NotificationLog> findByCoachIdAndTypeAndCreatedAtAfter(
            UUID coachId, NotificationLog.Type type, Instant after);

    /** Whether the client was already sent this recently. Failed attempts don't count: they never arrived. */
    @Query("""
        SELECT COUNT(n) > 0 FROM NotificationLog n
        WHERE n.coachId = :coachId AND n.clientId = :clientId AND n.type = :type
          AND n.createdAt > :after AND n.status <> 'FAILED'
        """)
    boolean wasSentSince(@Param("coachId") UUID coachId, @Param("clientId") UUID clientId,
                         @Param("type") NotificationLog.Type type, @Param("after") Instant after);
}
