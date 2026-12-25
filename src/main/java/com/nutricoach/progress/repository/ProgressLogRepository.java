package com.nutricoach.progress.repository;

import com.nutricoach.progress.entity.ProgressLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProgressLogRepository extends JpaRepository<ProgressLog, UUID> {

    List<ProgressLog> findByClientIdAndCoachIdOrderByLoggedDateDesc(UUID clientId, UUID coachId);

    List<ProgressLog> findByClientIdAndCoachIdAndLoggedDateBetweenOrderByLoggedDateAsc(
            UUID clientId, UUID coachId, LocalDate from, LocalDate to);

    Optional<ProgressLog> findByClientIdAndCoachIdAndLoggedDate(UUID clientId, UUID coachId, LocalDate loggedDate);

    Optional<ProgressLog> findByIdAndCoachId(UUID id, UUID coachId);

    /** The client's latest weight up to and including a date. */
    Optional<ProgressLog> findFirstByClientIdAndCoachIdAndWeightKgIsNotNullAndLoggedDateLessThanEqualOrderByLoggedDateDesc(
            UUID clientId, UUID coachId, LocalDate date);

    /** Newest logs across all clients — dashboard activity feed. */
    List<ProgressLog> findTop15ByCoachIdOrderByCreatedAtDesc(UUID coachId);

    /** Newest progress logs for one client — the client-detail Updates feed. */
    List<ProgressLog> findTop15ByCoachIdAndClientIdOrderByCreatedAtDesc(UUID coachId, UUID clientId);
}
