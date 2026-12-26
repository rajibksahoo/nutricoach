package com.nutricoach.ai.service;

import com.nutricoach.ai.entity.AiJob;
import com.nutricoach.ai.repository.AiJobRepository;
import com.nutricoach.billing.service.SubscriptionGate;
import com.nutricoach.common.exception.NutriCoachException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;

/** Counts what a coach asks AI for, and stops at a daily limit. Every call costs money. */
@Service
@RequiredArgsConstructor
public class AiUsage {

    private final AiJobRepository jobRepository;
    private final SubscriptionGate subscriptionGate;

    /** @param clientId null when it is not about one client */
    public AiJob start(UUID coachId, UUID clientId, AiJob.JobType type, int perDay, String limitReached) {
        subscriptionGate.requireAi(coachId);
        Instant midnight = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant();
        if (jobRepository.countByCoachIdAndJobTypeAndStatusNotAndCreatedAtGreaterThanEqual(
                coachId, type, AiJob.Status.FAILED, midnight) >= perDay) {
            throw NutriCoachException.tooManyRequests(limitReached);
        }
        return jobRepository.save(AiJob.builder().coachId(coachId).clientId(clientId).jobType(type)
                .status(AiJob.Status.PROCESSING).startedAt(Instant.now()).build());
    }

    public void done(AiJob job, Map<String, Object> output) {
        job.setOutputPayload(output);
        finish(job, AiJob.Status.COMPLETED, null);
    }

    /** A failed one does not count towards the limit. */
    public void failed(AiJob job, String error) {
        finish(job, AiJob.Status.FAILED, error);
    }

    private void finish(AiJob job, AiJob.Status status, String error) {
        job.setStatus(status);
        job.setCompletedAt(Instant.now());
        job.setErrorMessage(error);
        jobRepository.save(job);
    }
}
