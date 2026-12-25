package com.nutricoach.habits.repository;

import com.nutricoach.habits.entity.ClientTaskLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface ClientTaskLogRepository extends JpaRepository<ClientTaskLog, UUID> {

    /** Days with a habit or task done, oldest first. */
    @Query("SELECT DISTINCT l.logDate FROM ClientTaskLog l WHERE l.coachId = :coachId AND l.clientId = :clientId "
            + "AND l.done = TRUE ORDER BY l.logDate")
    List<LocalDate> findDoneDays(@Param("coachId") UUID coachId, @Param("clientId") UUID clientId);

    List<ClientTaskLog> findByCoachIdAndTaskIdInAndLogDateGreaterThanEqualOrderByLogDateAsc(
            UUID coachId, Collection<UUID> taskIds, LocalDate from);

    List<ClientTaskLog> findByCoachIdAndTaskId(UUID coachId, UUID taskId);
}
