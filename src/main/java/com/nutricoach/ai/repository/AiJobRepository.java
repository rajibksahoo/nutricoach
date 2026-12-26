package com.nutricoach.ai.repository;

import com.nutricoach.ai.entity.AiJob;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AiJobRepository extends JpaRepository<AiJob, UUID> {

    List<AiJob> findByCoachIdOrderByCreatedAtDesc(UUID coachId);

    Optional<AiJob> findByIdAndCoachId(UUID id, UUID coachId);

    /** Locked, so asking twice at once can't save a program twice. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT j FROM AiJob j WHERE j.id = :id AND j.coachId = :coachId AND j.jobType = :type")
    Optional<AiJob> findForUpdate(@Param("id") UUID id, @Param("coachId") UUID coachId, @Param("type") AiJob.JobType type);

    Optional<AiJob> findByIdAndCoachIdAndJobType(UUID id, UUID coachId, AiJob.JobType type);

    long countByCoachIdAndJobTypeAndStatusNotAndCreatedAtGreaterThanEqual(
            UUID coachId, AiJob.JobType type, AiJob.Status except, Instant since);

    long countByCoachIdAndClientIdAndJobTypeAndStatusNotAndCreatedAtGreaterThanEqual(
            UUID coachId, UUID clientId, AiJob.JobType type, AiJob.Status except, Instant since);
}
