package com.nutricoach.foodlog.repository;

import com.nutricoach.foodlog.entity.ClientFoodLog;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Every query is scoped to both the coach and the client. */
public interface ClientFoodLogRepository extends JpaRepository<ClientFoodLog, UUID> {

    List<ClientFoodLog> findByCoachIdAndClientIdAndLogDateBetweenAndDeletedAtIsNullOrderByCreatedAtAsc(
            UUID coachId, UUID clientId, LocalDate from, LocalDate to);

    Optional<ClientFoodLog> findByIdAndCoachIdAndClientIdAndDeletedAtIsNull(UUID id, UUID coachId, UUID clientId);

    /** The foods this client logged, last eaten first. */
    @Query("""
            SELECT l.foodItemId FROM ClientFoodLog l
            WHERE l.coachId = :coachId AND l.clientId = :clientId AND l.foodItemId IS NOT NULL AND l.deletedAt IS NULL
            GROUP BY l.foodItemId ORDER BY MAX(l.createdAt) DESC
            """)
    List<UUID> findRecentFoods(@Param("coachId") UUID coachId, @Param("clientId") UUID clientId, Limit limit);
}
