package com.nutricoach.health.repository;

import com.nutricoach.health.entity.ClientHealthDay;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Every query is scoped to both the coach and the client. */
public interface ClientHealthDayRepository extends JpaRepository<ClientHealthDay, UUID> {

    List<ClientHealthDay> findByCoachIdAndClientIdAndDayGreaterThanEqualOrderByDayDesc(UUID coachId, UUID clientId, LocalDate from);

    /** For good, not hidden: it is health data and the client asked for it to go. */
    @Modifying
    @Query("DELETE FROM ClientHealthDay d WHERE d.coachId = :coachId AND d.clientId = :clientId")
    void deleteAllOf(@Param("coachId") UUID coachId, @Param("clientId") UUID clientId);

    /** Two phones, or a retry, may send the same day at the same moment. A missing number leaves the old one. */
    @Modifying
    @Query(value = """
            INSERT INTO client_health_days (id, coach_id, client_id, day, steps, sleep_minutes, created_at, updated_at)
            VALUES (gen_random_uuid(), :coachId, :clientId, :day, :steps, :sleep, now(), now())
            ON CONFLICT (client_id, day) DO UPDATE SET steps = COALESCE(EXCLUDED.steps, client_health_days.steps),
                sleep_minutes = COALESCE(EXCLUDED.sleep_minutes, client_health_days.sleep_minutes), updated_at = now()
            """, nativeQuery = true)
    void upsert(@Param("coachId") UUID coachId, @Param("clientId") UUID clientId, @Param("day") LocalDate day,
                @Param("steps") Integer steps, @Param("sleep") Integer sleep);
}
