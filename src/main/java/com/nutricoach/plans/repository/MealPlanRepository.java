package com.nutricoach.plans.repository;

import com.nutricoach.plans.entity.MealPlan;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MealPlanRepository extends JpaRepository<MealPlan, UUID> {

    List<MealPlan> findByClientIdAndCoachIdAndDeletedAtIsNull(UUID clientId, UUID coachId);

    Optional<MealPlan> findByIdAndCoachIdAndDeletedAtIsNull(UUID id, UUID coachId);

    // Client portal — verifies plan belongs to both the client and coach
    Optional<MealPlan> findByIdAndClientIdAndCoachIdAndDeletedAtIsNull(UUID id, UUID clientId, UUID coachId);

    /** Client plans only; library plans have no client. */
    long countByCoachIdAndClientIdIsNotNullAndDeletedAtIsNull(UUID coachId);

    /** Drafts are the coach's unfinished work, so clients never see them. */
    List<MealPlan> findByClientIdAndCoachIdAndStatusNotAndDeletedAtIsNullOrderByCreatedAtDesc(
            UUID clientId, UUID coachId, MealPlan.Status hidden);

    List<MealPlan> findByClientIdAndCoachIdAndStatusAndDeletedAtIsNull(UUID clientId, UUID coachId, MealPlan.Status status);

    // Library plans
    List<MealPlan> findByCoachIdAndClientIdIsNullAndDeletedAtIsNullOrderByUpdatedAtDesc(UUID coachId);

    Optional<MealPlan> findByIdAndCoachIdAndClientIdIsNullAndDeletedAtIsNull(UUID id, UUID coachId);

    /** Active client plans that were copied from a library plan. */
    @Query("SELECT p FROM MealPlan p WHERE p.coachId = :coachId AND p.sourcePlanId IS NOT NULL " +
           "AND p.clientId IS NOT NULL AND p.status = com.nutricoach.plans.entity.MealPlan.Status.ACTIVE AND p.deletedAt IS NULL")
    List<MealPlan> findActiveCopies(@Param("coachId") UUID coachId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM MealPlan p WHERE p.id = :id AND p.coachId = :coachId AND p.deletedAt IS NULL")
    Optional<MealPlan> findForUpdate(@Param("id") UUID id, @Param("coachId") UUID coachId);

    @Modifying
    @Query("UPDATE MealPlan p SET p.updatedAt = :now WHERE p.id = :id")
    void touch(@Param("id") UUID id, @Param("now") Instant now);

    /** Plans of a given status ending inside a date window — dashboard "expiring soon". */
    List<MealPlan> findByCoachIdAndStatusAndDeletedAtIsNullAndEndDateBetween(
            UUID coachId, MealPlan.Status status, LocalDate from, LocalDate to);
}
