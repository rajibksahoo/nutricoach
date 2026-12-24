package com.nutricoach.messaging.repository;

import com.nutricoach.messaging.entity.SavedReply;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SavedReplyRepository extends JpaRepository<SavedReply, UUID> {

    List<SavedReply> findByCoachIdAndDeletedAtIsNullOrderByCreatedAtDesc(UUID coachId);

    Optional<SavedReply> findByIdAndCoachIdAndDeletedAtIsNull(UUID id, UUID coachId);
}
