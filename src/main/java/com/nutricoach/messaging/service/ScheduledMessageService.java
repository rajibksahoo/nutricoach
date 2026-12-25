package com.nutricoach.messaging.service;

import com.nutricoach.client.entity.Client;
import com.nutricoach.client.repository.ClientRepository;
import com.nutricoach.coach.entity.Coach;
import com.nutricoach.coach.repository.CoachRepository;
import com.nutricoach.common.exception.NutriCoachException;
import com.nutricoach.messaging.dto.ScheduleMessageRequest;
import com.nutricoach.messaging.dto.ScheduledMessageResponse;
import com.nutricoach.messaging.dto.WelcomeSeries;
import com.nutricoach.messaging.entity.ScheduledMessage;
import com.nutricoach.messaging.entity.ScheduledMessage.Source;
import com.nutricoach.messaging.entity.ScheduledMessage.Status;
import com.nutricoach.messaging.entity.WelcomeMessage;
import com.nutricoach.messaging.mapper.MessageMapper;
import com.nutricoach.messaging.repository.ScheduledMessageRepository;
import com.nutricoach.messaging.repository.WelcomeMessageRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Messages that wait for their time: ones a coach sends later, and the welcome series. */
@Service
@RequiredArgsConstructor
public class ScheduledMessageService {

    private static final int FURTHEST_DAYS = 366;
    /** How long a message that did not go out stays on the coach's list. */
    private static final int SHOW_NOT_SENT_DAYS = 7;

    private final ScheduledMessageRepository scheduledRepository;
    private final WelcomeMessageRepository welcomeRepository;
    private final ClientRepository clientRepository;
    private final CoachRepository coachRepository;
    private final MessageMapper messageMapper;

    // ── Send later ────────────────────────────────────────────────────────────

    /** For all of the clients or none. */
    @Transactional
    public List<ScheduledMessageResponse> schedule(UUID coachId, ScheduleMessageRequest req) {
        if (req.sendAt().isAfter(Instant.now().plus(FURTHEST_DAYS, ChronoUnit.DAYS))) {
            throw NutriCoachException.badRequest("Choose a time within the next year");
        }
        Map<UUID, Client> clients = clients(coachId);
        if (!clients.keySet().containsAll(req.clientIds())) throw NutriCoachException.notFound("Client not found");
        return scheduledRepository.saveAll(req.clientIds().stream().map(clientId -> ScheduledMessage.builder()
                        .coachId(coachId).clientId(clientId).content(req.content().strip())
                        .sendAt(req.sendAt()).source(Source.COACH).build()).toList()).stream()
                .map(m -> messageMapper.toResponse(m, clients.get(m.getClientId()).getName())).toList();
    }

    @Transactional(readOnly = true)
    public List<ScheduledMessageResponse> list(UUID coachId) {
        Map<UUID, Client> clients = clients(coachId);
        return scheduledRepository.findOpen(coachId, Instant.now().minus(SHOW_NOT_SENT_DAYS, ChronoUnit.DAYS)).stream()
                .filter(m -> clients.containsKey(m.getClientId()))
                .map(m -> messageMapper.toResponse(m, clients.get(m.getClientId()).getName())).toList();
    }

    /** Also clears one that did not go out. */
    @Transactional
    public void cancel(UUID coachId, UUID id) {
        ScheduledMessage message = scheduledRepository.findByIdAndCoachId(id, coachId)
                .filter(m -> m.getStatus() != Status.CANCELLED)
                .orElseThrow(() -> NutriCoachException.notFound("Message not found"));
        if (message.getStatus() == Status.SENT) throw NutriCoachException.conflict("This message was already sent");
        message.setStatus(Status.CANCELLED);
        scheduledRepository.save(message);
    }

    // ── The welcome series ────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public WelcomeSeries welcomeSeries(UUID coachId) {
        return new WelcomeSeries(requireCoach(coachId).isWelcomeSeriesOn(),
                welcomeRepository.findByCoachIdAndDeletedAtIsNullOrderByDayAscSendTimeAsc(coachId).stream()
                        .map(m -> new WelcomeSeries.Step(m.getDay(), m.getSendTime(), m.getContent())).toList());
    }

    /** Clients already in the series keep what they were given, unless it is turned off: then nothing more goes out. */
    @Transactional
    public WelcomeSeries saveWelcomeSeries(UUID coachId, WelcomeSeries series) {
        if (series.on() && series.messages().isEmpty()) {
            throw NutriCoachException.badRequest("Write at least one message before turning it on");
        }
        List<WelcomeMessage> old = welcomeRepository.findByCoachIdAndDeletedAtIsNullOrderByDayAscSendTimeAsc(coachId);
        old.forEach(m -> m.setDeletedAt(Instant.now()));
        welcomeRepository.saveAll(old);
        welcomeRepository.saveAll(series.messages().stream().map(s -> WelcomeMessage.builder()
                .coachId(coachId).day(s.day()).sendTime(s.time()).content(s.content().strip()).build()).toList());
        Coach coach = requireCoach(coachId);
        coach.setWelcomeSeriesOn(series.on());
        coachRepository.save(coach);
        if (!series.on()) scheduledRepository.cancelWaiting(coachId, Source.WELCOME);
        return welcomeSeries(coachId);
    }

    /** Called once per client, the first time they sign in. */
    @Transactional
    public void startWelcomeSeries(Client client) {
        UUID coachId = client.getCoachId();
        if (coachRepository.findById(coachId).filter(Coach::isWelcomeSeriesOn).isEmpty()) return;
        LocalDate today = LocalDate.now();
        scheduledRepository.saveAll(welcomeRepository.findByCoachIdAndDeletedAtIsNullOrderByDayAscSendTimeAsc(coachId).stream()
                .map(m -> ScheduledMessage.builder().coachId(coachId).clientId(client.getId()).content(m.getContent())
                        .sendAt(m.getDay() == 0 ? Instant.now()
                                : today.plusDays(m.getDay()).atTime(m.getSendTime()).atZone(ZoneId.systemDefault()).toInstant())
                        .source(Source.WELCOME).build()).toList());
    }

    private Map<UUID, Client> clients(UUID coachId) {
        return clientRepository.findByCoachIdAndDeletedAtIsNull(coachId).stream()
                .collect(Collectors.toMap(Client::getId, Function.identity()));
    }

    private Coach requireCoach(UUID coachId) {
        return coachRepository.findById(coachId).orElseThrow(() -> NutriCoachException.notFound("Coach not found"));
    }
}
