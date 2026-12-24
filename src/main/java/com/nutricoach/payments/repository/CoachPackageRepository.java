package com.nutricoach.payments.repository;

import com.nutricoach.payments.entity.CoachPackage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CoachPackageRepository extends JpaRepository<CoachPackage, UUID> {

    List<CoachPackage> findByCoachIdAndDeletedAtIsNullOrderByNameAsc(UUID coachId);

    Optional<CoachPackage> findByIdAndCoachIdAndDeletedAtIsNull(UUID id, UUID coachId);
}
