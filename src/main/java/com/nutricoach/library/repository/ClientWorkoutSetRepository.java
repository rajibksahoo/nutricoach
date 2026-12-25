package com.nutricoach.library.repository;

import com.nutricoach.library.entity.ClientWorkoutSet;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Every query is scoped to both the coach and the client. */
public interface ClientWorkoutSetRepository extends JpaRepository<ClientWorkoutSet, UUID> {

    List<ClientWorkoutSet> findByCoachIdAndClientIdAndCompletionIdInOrderBySetNumberAsc(
            UUID coachId, UUID clientId, Collection<UUID> completionIds);

    /** Newest first, so a limit keeps the latest sessions. */
    List<ClientWorkoutSet> findByCoachIdAndClientIdAndExerciseIdOrderByPerformedOnDescSetNumberAsc(
            UUID coachId, UUID clientId, UUID exerciseId, Limit limit);

    List<ClientWorkoutSet> findByCoachIdAndClientIdAndPerformedOnBetween(
            UUID coachId, UUID clientId, LocalDate from, LocalDate to);

    List<ClientWorkoutSet> findByCoachIdAndClientIdAndExerciseIdInAndPerformedOnBetween(
            UUID coachId, UUID clientId, Collection<UUID> exerciseIds, LocalDate from, LocalDate to);

    /** For each exercise, the sets from the last day it was done before {@code date}. */
    @Query("""
            SELECT s FROM ClientWorkoutSet s
            WHERE s.coachId = :coachId AND s.clientId = :clientId AND s.exerciseId IN :exerciseIds
              AND s.performedOn = (SELECT MAX(p.performedOn) FROM ClientWorkoutSet p
                                   WHERE p.coachId = :coachId AND p.clientId = :clientId
                                     AND p.exerciseId = s.exerciseId AND p.performedOn < :date)
            ORDER BY s.setNumber
            """)
    List<ClientWorkoutSet> findLastBefore(@Param("coachId") UUID coachId, @Param("clientId") UUID clientId,
                                          @Param("exerciseIds") Collection<UUID> exerciseIds,
                                          @Param("date") LocalDate date);

    /**
     * The client's best set of each exercise: heaviest, then most reps, then longest. The earliest
     * wins a tie, because that is the day the record was set.
     */
    @Query(value = """
            SELECT DISTINCT ON (exercise_id) * FROM client_workout_sets
            WHERE coach_id = :coachId AND client_id = :clientId
              AND (weight_kg > 0 OR reps > 0 OR duration_seconds > 0)
            ORDER BY exercise_id, COALESCE(weight_kg, 0) DESC, COALESCE(reps, 0) DESC,
                     COALESCE(duration_seconds, 0) DESC, performed_on, set_number
            """, nativeQuery = true)
    List<ClientWorkoutSet> findBests(@Param("coachId") UUID coachId, @Param("clientId") UUID clientId);

    @Query(value = """
            SELECT DISTINCT ON (exercise_id) * FROM client_workout_sets
            WHERE coach_id = :coachId AND client_id = :clientId AND completion_id <> :completionId
              AND exercise_id IN (:exerciseIds) AND (weight_kg > 0 OR reps > 0 OR duration_seconds > 0)
            ORDER BY exercise_id, COALESCE(weight_kg, 0) DESC, COALESCE(reps, 0) DESC,
                     COALESCE(duration_seconds, 0) DESC
            """, nativeQuery = true)
    List<ClientWorkoutSet> findBestsOutside(@Param("coachId") UUID coachId, @Param("clientId") UUID clientId,
                                            @Param("completionId") UUID completionId,
                                            @Param("exerciseIds") Collection<UUID> exerciseIds);

    /** The first day the client lifted more than they ever had before on some exercise. Null until then. */
    @Query(value = """
            SELECT MIN(performed_on) FROM (
                SELECT performed_on, weight_kg, MAX(weight_kg) OVER (PARTITION BY exercise_id ORDER BY performed_on
                    RANGE BETWEEN UNBOUNDED PRECEDING AND INTERVAL '1 day' PRECEDING) AS before
                FROM client_workout_sets
                WHERE coach_id = :coachId AND client_id = :clientId AND weight_kg > 0) t
            WHERE weight_kg > before
            """, nativeQuery = true)
    LocalDate findFirstRecord(@Param("coachId") UUID coachId, @Param("clientId") UUID clientId);

    @Modifying
    @Query("DELETE FROM ClientWorkoutSet s WHERE s.coachId = :coachId AND s.completionId = :completionId "
            + "AND s.sectionExerciseId IN :lines")
    void deleteLines(@Param("coachId") UUID coachId, @Param("completionId") UUID completionId,
                     @Param("lines") Collection<UUID> lines);
}
