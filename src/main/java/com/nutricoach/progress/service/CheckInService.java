package com.nutricoach.progress.service;

import com.nutricoach.client.entity.Client;
import com.nutricoach.client.repository.ClientRepository;
import com.nutricoach.common.exception.NutriCoachException;
import com.nutricoach.forms.entity.FormAnswer;
import com.nutricoach.forms.entity.FormQuestion;
import com.nutricoach.forms.service.ClientFormService;
import com.nutricoach.forms.service.FormAnswers;
import com.nutricoach.plans.repository.MealPlanRepository;
import com.nutricoach.progress.dto.CheckInResponse;
import com.nutricoach.progress.dto.CreateCheckInRequest;
import com.nutricoach.progress.dto.UpdateCheckInRequest;
import com.nutricoach.progress.entity.CheckIn;
import com.nutricoach.progress.mapper.ProgressMapper;
import com.nutricoach.progress.repository.CheckInRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CheckInService {

    private final CheckInRepository checkInRepository;
    private final ClientRepository clientRepository;
    private final MealPlanRepository mealPlanRepository;
    private final ProgressMapper progressMapper;
    private final ClientFormService clientFormService;
    private final CheckInNotifier notifier;

    /** A check-in recorded by the coach, which skips the questions meant for the client. */
    @Transactional
    public CheckInResponse create(UUID clientId, UUID coachId, CreateCheckInRequest req) {
        Client client = requireClientOwned(clientId, coachId);
        return progressMapper.toResponse(save(client, req, false, req.coachNotes(), null));
    }

    /** A check-in from the client, who answers the coach's questions but may not write coach notes. */
    @Transactional
    public CheckInResponse submit(UUID clientId, UUID coachId, CreateCheckInRequest req) {
        Client client = requireClientOwned(clientId, coachId);
        List<FormQuestion> questions = clientFormService.checkInQuestions(clientId, coachId).questions();
        CheckIn checkIn = save(client, req, true, null,
                questions.isEmpty() ? null : FormAnswers.check(questions, req.answers()));
        notifier.tellCoachInBackground(client);
        return progressMapper.toResponse(checkIn);
    }

    private CheckIn save(Client client, CreateCheckInRequest req, boolean sentByClient,
                         String coachNotes, List<FormAnswer> answers) {
        UUID clientId = client.getId();
        UUID coachId = client.getCoachId();

        if (req.mealPlanId() != null) {
            mealPlanRepository.findByIdAndClientIdAndCoachIdAndDeletedAtIsNull(req.mealPlanId(), clientId, coachId)
                    .orElseThrow(() -> NutriCoachException.notFound("Meal plan not found"));
        }

        if (checkInRepository.existsByClientIdAndCoachIdAndCheckInDateAndDeletedAtIsNull(clientId, coachId, req.checkInDate())) {
            throw NutriCoachException.conflict("A check-in already exists for this date");
        }

        CheckIn checkIn = CheckIn.builder()
                .clientId(clientId)
                .coachId(coachId)
                .mealPlanId(req.mealPlanId())
                .checkInDate(req.checkInDate())
                .adherencePercent(req.adherencePercent())
                .clientNotes(req.clientNotes())
                .coachNotes(coachNotes)
                .answers(answers)
                .sentByClient(sentByClient)
                .build();

        // Flushed, so a second one for the same date fails here and not after the coach was told.
        return checkInRepository.saveAndFlush(checkIn);
    }

    @Transactional(readOnly = true)
    public List<CheckInResponse> getHistory(UUID clientId, UUID coachId) {
        requireClientOwned(clientId, coachId);
        return checkInRepository
                .findByClientIdAndCoachIdAndDeletedAtIsNullOrderByCheckInDateDesc(clientId, coachId)
                .stream().map(progressMapper::toResponse).toList();
    }

    /**
     * Edit a check-in, including the coach's reply.
     *
     * <p>This is what makes a client-submitted check-in a conversation rather
     * than a write-only void: {@code coachNotes} could only be set at creation,
     * so a coach had no way to respond to one the client had filed. The portal
     * already renders the reply.
     */
    @Transactional
    public CheckInResponse update(UUID clientId, UUID checkInId, UUID coachId, UpdateCheckInRequest req) {
        Client client = requireClientOwned(clientId, coachId);
        CheckIn checkIn = require(clientId, checkInId, coachId);

        if (req.adherencePercent() != null) checkIn.setAdherencePercent(req.adherencePercent());
        if (req.clientNotes() != null) checkIn.setClientNotes(req.clientNotes());
        if (req.coachNotes() != null) reply(checkIn, client, req.coachNotes());

        return progressMapper.toResponse(checkInRepository.save(checkIn));
    }

    /** The coach has dealt with a check-in, with a reply or without one. */
    @Transactional
    public CheckInResponse review(UUID checkInId, UUID coachId, String reply) {
        CheckIn checkIn = checkInRepository.findByIdAndCoachIdAndDeletedAtIsNull(checkInId, coachId)
                .orElseThrow(() -> NutriCoachException.notFound("Check-in not found"));
        Client client = requireClientOwned(checkIn.getClientId(), coachId);

        if (StringUtils.hasText(reply)) {
            String text = reply.strip();
            // Answered on another device in the meantime: do not replace what the client may have read.
            if (StringUtils.hasText(checkIn.getCoachNotes()) && !text.equals(checkIn.getCoachNotes())) {
                throw NutriCoachException.conflict("You have already replied to this check-in");
            }
            reply(checkIn, client, text);
        }
        if (checkIn.getReviewedAt() == null) checkIn.setReviewedAt(Instant.now());
        return progressMapper.toResponse(checkInRepository.save(checkIn));
    }

    /** Correcting a reply does not tell the client again. */
    private void reply(CheckIn checkIn, Client client, String text) {
        boolean first = StringUtils.hasText(text) && !StringUtils.hasText(checkIn.getCoachNotes());
        checkIn.setCoachNotes(text);
        if (!first) return;
        if (checkIn.getReviewedAt() == null) checkIn.setReviewedAt(Instant.now());
        if (checkIn.isSentByClient()) notifier.tellClientInBackground(client, checkIn.getId());
    }

    @Transactional
    public void delete(UUID clientId, UUID checkInId, UUID coachId) {
        CheckIn checkIn = require(clientId, checkInId, coachId);
        checkIn.setDeletedAt(Instant.now());
        checkInRepository.save(checkIn);
    }

    /**
     * A check-in is addressed through its client, so it must actually belong to
     * that client — otherwise one coach's check-in id could be edited under a
     * different client of theirs.
     */
    private CheckIn require(UUID clientId, UUID checkInId, UUID coachId) {
        requireClientOwned(clientId, coachId);
        CheckIn checkIn = checkInRepository.findByIdAndCoachIdAndDeletedAtIsNull(checkInId, coachId)
                .orElseThrow(() -> NutriCoachException.notFound("Check-in not found"));
        if (!checkIn.getClientId().equals(clientId)) {
            throw NutriCoachException.notFound("Check-in not found");
        }
        return checkIn;
    }

    private Client requireClientOwned(UUID clientId, UUID coachId) {
        return clientRepository.findByIdAndCoachIdAndDeletedAtIsNull(clientId, coachId)
                .orElseThrow(() -> NutriCoachException.notFound("Client not found"));
    }
}
