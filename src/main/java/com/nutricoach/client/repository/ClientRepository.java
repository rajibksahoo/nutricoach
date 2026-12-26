package com.nutricoach.client.repository;

import com.nutricoach.client.entity.Client;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ClientRepository extends JpaRepository<Client, UUID> {

    List<Client> findByCoachIdAndDeletedAtIsNull(UUID coachId);

    List<Client> findByCoachIdAndStatusAndDeletedAtIsNull(UUID coachId, Client.Status status);

    List<Client> findAllByStatusAndDeletedAtIsNull(Client.Status status);

    Optional<Client> findByIdAndCoachIdAndDeletedAtIsNull(UUID id, UUID coachId);

    boolean existsByCoachIdAndPhoneAndDeletedAtIsNull(UUID coachId, String phone);

    List<Client> findAllByCoachId(UUID coachId);

    long countByCoachIdAndDeletedAtIsNull(UUID coachId);

    long countByCoachIdAndStatusAndDeletedAtIsNull(UUID coachId, Client.Status status);

    List<Client> findTop5ByCoachIdAndDeletedAtIsNullOrderByCreatedAtDesc(UUID coachId);

    @Query("SELECT c FROM Client c WHERE c.coachId = :coachId AND c.deletedAt IS NULL " +
           "AND NOT EXISTS (SELECT mp FROM MealPlan mp WHERE mp.clientId = c.id AND mp.deletedAt IS NULL)")
    List<Client> findClientsWithoutMealPlan(@Param("coachId") UUID coachId);

    interface LastActivity {
        UUID getClientId();
        Instant getLastAt();
    }

    /** When each client last did something themselves. Steps and sleep arrive on their own, so they are left out. */
    @Query(value = """
            SELECT client_id AS "clientId", MAX(at) AS "lastAt" FROM (
                SELECT client_id, completed_at AS at FROM client_workout_completions WHERE coach_id = :coachId AND deleted_at IS NULL
                UNION ALL SELECT client_id, created_at FROM client_food_logs WHERE coach_id = :coachId AND deleted_at IS NULL
                UNION ALL SELECT client_id, updated_at FROM client_task_logs WHERE coach_id = :coachId
                UNION ALL SELECT client_id, created_at FROM progress_logs WHERE coach_id = :coachId
                UNION ALL SELECT client_id, created_at FROM check_ins WHERE coach_id = :coachId AND sent_by_client AND deleted_at IS NULL
                UNION ALL SELECT client_id, submitted_at FROM client_forms WHERE coach_id = :coachId AND deleted_at IS NULL
                UNION ALL SELECT client_id, created_at FROM messages WHERE coach_id = :coachId AND sender_type = 'CLIENT'
            ) did WHERE at IS NOT NULL GROUP BY client_id
            """, nativeQuery = true)
    List<LastActivity> findLastActivity(@Param("coachId") UUID coachId);

    // Client portal auth
    Optional<Client> findByPhoneAndCoachIdAndDeletedAtIsNull(String phone, UUID coachId);

    /**
     * The one active client on this number, whichever coach holds them.
     *
     * <p>Safe because changeset 028 makes {@code phone} unique among active
     * clients; the portal uses it so a client can sign in with their number
     * alone instead of needing a link carrying their coach's id.
     */
    Optional<Client> findByPhoneAndDeletedAtIsNull(String phone);

    boolean existsByPhoneAndDeletedAtIsNull(String phone);

    /** Of these numbers, the ones someone already has, whichever coach holds them. */
    List<Client> findByPhoneInAndDeletedAtIsNull(Collection<String> phones);
}
