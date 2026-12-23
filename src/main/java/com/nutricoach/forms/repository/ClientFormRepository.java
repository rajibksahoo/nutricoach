package com.nutricoach.forms.repository;

import com.nutricoach.forms.entity.ClientForm;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ClientFormRepository extends JpaRepository<ClientForm, UUID> {

    List<ClientForm> findByClientIdAndCoachIdAndDeletedAtIsNullOrderByCreatedAtDesc(UUID clientId, UUID coachId);

    Optional<ClientForm> findByIdAndClientIdAndCoachIdAndDeletedAtIsNull(UUID id, UUID clientId, UUID coachId);

    boolean existsByClientIdAndCoachIdAndFormIdAndSubmittedAtIsNullAndDeletedAtIsNull(
            UUID clientId, UUID coachId, UUID formId);

    /** Newest filled-in forms across all clients — dashboard activity feed. */
    List<ClientForm> findTop15ByCoachIdAndSubmittedAtIsNotNullAndDeletedAtIsNullOrderBySubmittedAtDesc(UUID coachId);

    /** Newest filled-in forms of one client — the client-detail Updates feed. */
    List<ClientForm> findTop15ByCoachIdAndClientIdAndSubmittedAtIsNotNullAndDeletedAtIsNullOrderBySubmittedAtDesc(
            UUID coachId, UUID clientId);
}
