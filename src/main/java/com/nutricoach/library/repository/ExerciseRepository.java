package com.nutricoach.library.repository;

import com.nutricoach.library.entity.Exercise;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Exercises with no coach are built in. Never query without the coach: it would leak other coaches' exercises. */
public interface ExerciseRepository extends JpaRepository<Exercise, UUID> {

    /** Built-in exercises plus the coach's own. */
    @Query("SELECT e FROM Exercise e WHERE (e.coachId IS NULL OR e.coachId = :coachId) AND e.deletedAt IS NULL ORDER BY e.name")
    List<Exercise> findAvailableTo(@Param("coachId") UUID coachId);

    @Query("SELECT e FROM Exercise e WHERE e.id = :id AND (e.coachId IS NULL OR e.coachId = :coachId) AND e.deletedAt IS NULL")
    Optional<Exercise> findAvailableById(@Param("id") UUID id, @Param("coachId") UUID coachId);

    /** Also finds deleted ones, for a workout that was done before the coach deleted the exercise. */
    @Query("SELECT e FROM Exercise e WHERE e.id = :id AND (e.coachId IS NULL OR e.coachId = :coachId)")
    Optional<Exercise> findOnceAvailableById(@Param("id") UUID id, @Param("coachId") UUID coachId);

    /** The coach's own only: built-in exercises cannot be changed. */
    Optional<Exercise> findByIdAndCoachIdAndDeletedAtIsNull(UUID id, UUID coachId);
}
