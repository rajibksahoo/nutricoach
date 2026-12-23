package com.nutricoach.forms.repository;

import com.nutricoach.forms.entity.Form;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface FormRepository extends JpaRepository<Form, UUID> {

    List<Form> findByCoachIdAndDeletedAtIsNullOrderByNameAsc(UUID coachId);

    Optional<Form> findByIdAndCoachIdAndDeletedAtIsNull(UUID id, UUID coachId);

    List<Form> findByCoachIdAndTypeAndAutomaticTrueAndDeletedAtIsNull(UUID coachId, Form.Type type);
}
