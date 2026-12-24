package com.nutricoach.payments.service;

import com.nutricoach.common.exception.NutriCoachException;
import com.nutricoach.payments.dto.PackageResponse;
import com.nutricoach.payments.dto.SavePackageRequest;
import com.nutricoach.payments.entity.CoachPackage;
import com.nutricoach.payments.mapper.PaymentMapper;
import com.nutricoach.payments.repository.CoachPackageRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** The coach's price list. */
@Service
@RequiredArgsConstructor
public class PackageService {

    private final CoachPackageRepository packageRepository;
    private final PaymentMapper paymentMapper;

    @Transactional(readOnly = true)
    public List<PackageResponse> list(UUID coachId) {
        return packageRepository.findByCoachIdAndDeletedAtIsNullOrderByNameAsc(coachId).stream()
                .map(paymentMapper::toResponse).toList();
    }

    @Transactional
    public PackageResponse create(UUID coachId, SavePackageRequest req) {
        return save(CoachPackage.builder().coachId(coachId).build(), req);
    }

    @Transactional
    public PackageResponse update(UUID id, UUID coachId, SavePackageRequest req) {
        return save(require(id, coachId), req);
    }

    @Transactional
    public void delete(UUID id, UUID coachId) {
        CoachPackage coachPackage = require(id, coachId);
        coachPackage.setDeletedAt(Instant.now());
        packageRepository.save(coachPackage);
    }

    private PackageResponse save(CoachPackage coachPackage, SavePackageRequest req) {
        coachPackage.setName(req.name().strip());
        coachPackage.setAmountPaise(req.amountPaise());
        coachPackage.setRepeatMonths(req.repeatMonths());
        return paymentMapper.toResponse(packageRepository.save(coachPackage));
    }

    private CoachPackage require(UUID id, UUID coachId) {
        return packageRepository.findByIdAndCoachIdAndDeletedAtIsNull(id, coachId)
                .orElseThrow(() -> NutriCoachException.notFound("Package not found"));
    }
}
