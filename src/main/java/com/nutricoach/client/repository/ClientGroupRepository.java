package com.nutricoach.client.repository;

import com.nutricoach.client.entity.ClientGroup;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ClientGroupRepository extends JpaRepository<ClientGroup, UUID> {

    @EntityGraph(attributePaths = "clientIds")
    List<ClientGroup> findByCoachIdAndDeletedAtIsNullOrderByNameAsc(UUID coachId);

    Optional<ClientGroup> findByIdAndCoachIdAndDeletedAtIsNull(UUID id, UUID coachId);

    Optional<ClientGroup> findByCoachIdAndNameIgnoreCaseAndDeletedAtIsNull(UUID coachId, String name);
}
