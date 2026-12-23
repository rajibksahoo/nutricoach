package com.nutricoach.habits.repository;

import com.nutricoach.habits.entity.ClientTask;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ClientTaskRepository extends JpaRepository<ClientTask, UUID> {

    /** The coach's library templates. */
    List<ClientTask> findByCoachIdAndClientIdIsNullAndDeletedAtIsNullOrderByNameAsc(UUID coachId);

    List<ClientTask> findByCoachIdAndClientIdAndDeletedAtIsNullOrderByCreatedAtAsc(UUID coachId, UUID clientId);

    Optional<ClientTask> findByIdAndCoachIdAndDeletedAtIsNull(UUID id, UUID coachId);

    Optional<ClientTask> findByIdAndClientIdAndCoachIdAndDeletedAtIsNull(UUID id, UUID clientId, UUID coachId);

    /** Everything clients of any coach asked to be reminded of. Only for the reminder job. */
    List<ClientTask> findByRemindTrueAndClientIdIsNotNullAndDeletedAtIsNull();
}
