package com.nutricoach.library.repository;

import com.nutricoach.library.entity.ClientExerciseMax;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ClientExerciseMaxRepository extends JpaRepository<ClientExerciseMax, UUID> {

    List<ClientExerciseMax> findByCoachIdAndClientIdAndDeletedAtIsNull(UUID coachId, UUID clientId);

    Optional<ClientExerciseMax> findByCoachIdAndClientIdAndExerciseIdAndDeletedAtIsNull(
            UUID coachId, UUID clientId, UUID exerciseId);
}
