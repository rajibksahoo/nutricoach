package com.nutricoach.library.repository;

import com.nutricoach.library.entity.ClientWorkoutSchedule;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ClientWorkoutScheduleRepository extends JpaRepository<ClientWorkoutSchedule, UUID> {

    List<ClientWorkoutSchedule> findByCoachIdAndClientIdAndScheduledDateBetweenAndDeletedAtIsNullOrderByScheduledDateAsc(
            UUID coachId, UUID clientId, LocalDate from, LocalDate to);

    List<ClientWorkoutSchedule> findByCoachIdAndClientIdAndDeletedAtIsNullOrderByScheduledDateAsc(UUID coachId, UUID clientId);

    List<ClientWorkoutSchedule> findByCoachIdAndClientIdAndScheduledDateGreaterThanEqualAndDeletedAtIsNull(
            UUID coachId, UUID clientId, LocalDate from);

    Optional<ClientWorkoutSchedule> findByIdAndCoachIdAndDeletedAtIsNull(UUID id, UUID coachId);

    /** Every client's sessions booked for one date — dashboard "today" panel. */
    List<ClientWorkoutSchedule> findByCoachIdAndScheduledDateAndDeletedAtIsNull(UUID coachId, LocalDate scheduledDate);

    interface WorkoutsPlanned {
        UUID getClientId();
        long getPlanned();
        long getDone();
    }

    /**
     * What each client had on their calendar, from programs and single workouts, and how much of it they did. The same
     * workout twice on a day counts once. A day before the coach added the workout or program does not count.
     */
    @Query(value = """
            SELECT p.client_id AS "clientId", COUNT(*) AS "planned", COUNT(done.id) AS "done"
            FROM (
                SELECT s.client_id, s.workout_id, s.scheduled_date AS day
                FROM client_workout_schedules s
                WHERE s.coach_id = :coachId AND s.deleted_at IS NULL AND s.scheduled_date BETWEEN :from AND :to
                  AND CAST(s.created_at AS date) <= s.scheduled_date
                UNION
                SELECT a.client_id, pd.workout_id, a.first_day + pd.day_number - 1
                FROM (SELECT client_id, program_id, CAST(assigned_at AS date) AS added,
                             COALESCE(start_date, CAST(assigned_at AS date)) AS first_day
                      FROM client_program_assignments WHERE coach_id = :coachId AND deleted_at IS NULL) a
                JOIN programs pr ON pr.id = a.program_id AND pr.coach_id = :coachId AND pr.deleted_at IS NULL
                JOIN program_days pd ON pd.program_id = pr.id AND pd.workout_id IS NOT NULL
                WHERE a.first_day + pd.day_number - 1 BETWEEN :from AND :to AND a.added <= a.first_day + pd.day_number - 1
            ) p
            JOIN workouts w ON w.id = p.workout_id AND w.coach_id = :coachId AND w.deleted_at IS NULL
            LEFT JOIN client_workout_completions done ON done.client_id = p.client_id AND done.workout_id = p.workout_id
                AND done.workout_date = p.day AND done.coach_id = :coachId AND done.deleted_at IS NULL
            GROUP BY p.client_id
            """, nativeQuery = true)
    List<WorkoutsPlanned> countPlanned(@Param("coachId") UUID coachId, @Param("from") LocalDate from, @Param("to") LocalDate to);
}
