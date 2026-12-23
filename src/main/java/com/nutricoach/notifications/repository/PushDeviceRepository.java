package com.nutricoach.notifications.repository;

import com.nutricoach.notifications.entity.PushDevice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PushDeviceRepository extends JpaRepository<PushDevice, UUID> {

    /** Devices of one person, newest first: a client, or the coach when {@code clientId} is null. */
    @Query("""
        SELECT d FROM PushDevice d
        WHERE d.coachId = :coachId AND d.deletedAt IS NULL
          AND (d.clientId = :clientId OR (:clientId IS NULL AND d.clientId IS NULL))
        ORDER BY d.updatedAt DESC
        """)
    List<PushDevice> findForPerson(UUID coachId, UUID clientId);

    /**
     * Not limited to a coach on purpose: a browser that changes hands keeps its address, and must stop
     * getting the previous person's alerts. The address is a secret only that browser knows.
     */
    Optional<PushDevice> findByAddress(String address);

    /** Every client with push on, for the reminder job. Each row carries its coach. */
    @Query("""
        SELECT DISTINCT d.coachId AS coachId, d.clientId AS clientId FROM PushDevice d
        WHERE d.clientId IS NOT NULL AND d.deletedAt IS NULL
        """)
    List<ClientWithPush> findClientsWithPush();

    interface ClientWithPush {
        UUID getCoachId();
        UUID getClientId();
    }
}
