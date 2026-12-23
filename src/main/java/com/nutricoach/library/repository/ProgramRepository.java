package com.nutricoach.library.repository;

import com.nutricoach.library.entity.Program;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProgramRepository extends JpaRepository<Program, UUID> {

    List<Program> findByCoachIdAndClientIdIsNullAndDeletedAtIsNullOrderByNameAsc(UUID coachId);

    /** Split the library from the templates picker — see the is_template flag. */
    List<Program> findByCoachIdAndClientIdIsNullAndIsTemplateAndDeletedAtIsNullOrderByNameAsc(UUID coachId, boolean isTemplate);

    /** The copies of a library program that were changed for one client. */
    List<Program> findByCoachIdAndSourceProgramIdAndDeletedAtIsNull(UUID coachId, UUID sourceProgramId);

    Optional<Program> findByIdAndCoachIdAndDeletedAtIsNull(UUID id, UUID coachId);
}
