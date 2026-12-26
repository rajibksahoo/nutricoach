package com.nutricoach.ai.service;

import com.nutricoach.ai.dto.ProgramDraftJobResponse;
import com.nutricoach.ai.entity.AiJob;
import com.nutricoach.ai.repository.AiJobRepository;
import com.nutricoach.common.exception.NutriCoachException;
import com.nutricoach.library.dto.ProgramDraft;
import com.nutricoach.library.entity.Exercise;
import com.nutricoach.library.repository.ExerciseRepository;
import com.nutricoach.library.service.ExerciseNames;
import com.nutricoach.library.service.ProgramDraftService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** A coach's own words in, a program to correct out. Nothing reaches the library until the coach saves it. */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiProgramService {

    private static final int PER_DAY = 10;
    private static final Duration PATIENCE = Duration.ofMinutes(4);
    /** Long enough that only a restart of the server explains a job that is still running. */
    private static final Duration GIVEN_UP = PATIENCE.plusMinutes(2);
    /** Twelve weeks written out in full, with room to think. */
    private static final int TOKENS = 40_000;
    private static final String FAILED = "We couldn't turn this into a program. Try again, or say it differently.";
    private static final String TOO_LONG = "This plan is too long to read in one go. Paste fewer weeks at a time.";

    private final OpenAiClient openAi;
    private final AiUsage usage;
    private final AiJobRepository jobRepository;
    private final ExerciseRepository exerciseRepository;
    private final ProgramDraftService draftService;
    private final ObjectMapper objectMapper;

    public ProgramDraftJobResponse start(UUID coachId) {
        return toResponse(usage.start(coachId, null, AiJob.JobType.PROGRAM_DRAFT, PER_DAY,
                "You have used all " + PER_DAY + " AI programs for today. More tomorrow."));
    }

    /** Not in a transaction: this takes up to minutes, and a database connection should not wait for it. */
    @Async
    public void write(UUID jobId, UUID coachId, String text) {
        AiJob job = jobRepository.findByIdAndCoachIdAndJobType(jobId, coachId, AiJob.JobType.PROGRAM_DRAFT).orElseThrow();
        try {
            List<Exercise> exercises = exerciseRepository.findAvailableTo(coachId);
            String answer = openAi.isStub() ? ProgramAnswer.STUB
                    : openAi.json(ProgramAnswer.SYSTEM, prompt(text, exercises), ProgramAnswer.SCHEMA, TOKENS, PATIENCE);
            ProgramDraft draft = ProgramAnswer.read(objectMapper.readTree(answer), ExerciseNames.of(exercises));
            usage.done(job, Map.of("draft", objectMapper.convertValue(draft, Map.class)));
        } catch (OpenAiClient.AnswerTooLongException e) {
            log.warn("A program did not fit in one answer: job={}", jobId);
            usage.failed(job, TOO_LONG);
        } catch (NutriCoachException e) {
            usage.failed(job, e.getMessage());
        } catch (Exception e) {
            log.error("Writing a program failed: job={}", jobId, e);
            usage.failed(job, FAILED);
        }
    }

    @Transactional(readOnly = true)
    public ProgramDraftJobResponse get(UUID jobId, UUID coachId) {
        return toResponse(jobRepository.findByIdAndCoachIdAndJobType(jobId, coachId, AiJob.JobType.PROGRAM_DRAFT)
                .orElseThrow(AiProgramService::notFound));
    }

    /** Saving the same draft again gives the program it already became. */
    @Transactional
    public UUID save(UUID jobId, UUID coachId, ProgramDraft corrected) {
        AiJob job = jobRepository.findForUpdate(jobId, coachId, AiJob.JobType.PROGRAM_DRAFT)
                .orElseThrow(AiProgramService::notFound);
        if (job.getStatus() != AiJob.Status.COMPLETED) throw NutriCoachException.conflict("This program is not ready yet");
        UUID saved = programId(job);
        if (saved != null) return saved;
        UUID programId = draftService.save(coachId, corrected);
        Map<String, Object> output = new HashMap<>(job.getOutputPayload());
        output.put("programId", programId.toString());
        job.setOutputPayload(output);
        return programId;
    }

    /** Only the built-in names: the coach's own exercises are matched here and are not sent. */
    private static String prompt(String text, List<Exercise> exercises) {
        return "Exercise names to use where they fit:\n"
                + exercises.stream().filter(e -> e.getCoachId() == null).map(Exercise::getName).collect(Collectors.joining("; "))
                + "\n\nWhat the coach wrote:\n" + text.strip();
    }

    private ProgramDraftJobResponse toResponse(AiJob job) {
        boolean stuck = job.getStatus() == AiJob.Status.PROCESSING && job.getStartedAt().isBefore(Instant.now().minus(GIVEN_UP));
        Object draft = job.getOutputPayload() == null ? null : job.getOutputPayload().get("draft");
        return new ProgramDraftJobResponse(job.getId(), stuck ? AiJob.Status.FAILED : job.getStatus(),
                stuck ? FAILED : job.getErrorMessage(),
                draft == null ? null : objectMapper.convertValue(draft, ProgramDraft.class), programId(job));
    }

    private static UUID programId(AiJob job) {
        Object id = job.getOutputPayload() == null ? null : job.getOutputPayload().get("programId");
        return id == null ? null : UUID.fromString(id.toString());
    }

    private static NutriCoachException notFound() {
        return NutriCoachException.notFound("Program draft not found");
    }
}
