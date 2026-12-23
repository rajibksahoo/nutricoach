package com.nutricoach.habits.repository;

import com.nutricoach.habits.entity.ClientTaskLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface ClientTaskLogRepository extends JpaRepository<ClientTaskLog, UUID> {

    List<ClientTaskLog> findByCoachIdAndTaskIdInAndLogDateGreaterThanEqualOrderByLogDateAsc(
            UUID coachId, Collection<UUID> taskIds, LocalDate from);

    List<ClientTaskLog> findByCoachIdAndTaskId(UUID coachId, UUID taskId);
}
