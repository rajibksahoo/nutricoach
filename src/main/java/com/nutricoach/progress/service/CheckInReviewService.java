package com.nutricoach.progress.service;

import com.nutricoach.client.entity.Client;
import com.nutricoach.client.repository.ClientRepository;
import com.nutricoach.common.exception.NutriCoachException;
import com.nutricoach.library.service.PortalWorkoutService;
import com.nutricoach.progress.dto.CheckInReviewResponse;
import com.nutricoach.progress.dto.CheckInReviewResponse.Weight;
import com.nutricoach.progress.dto.CheckInToReviewResponse;
import com.nutricoach.progress.dto.ClientPhotoResponse;
import com.nutricoach.progress.entity.CheckIn;
import com.nutricoach.progress.entity.ProgressLog;
import com.nutricoach.progress.mapper.ProgressMapper;
import com.nutricoach.progress.repository.CheckInRepository;
import com.nutricoach.progress.repository.ProgressLogRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/** What a coach needs to answer the check-ins their clients sent, one after another. */
@Service
@RequiredArgsConstructor
public class CheckInReviewService {

    /** What a client's first check-in looks back on. */
    private static final int FIRST_PERIOD_DAYS = 7;

    private final CheckInRepository checkInRepository;
    private final ClientRepository clientRepository;
    private final ProgressLogRepository progressLogRepository;
    private final ProgressService progressService;
    private final PortalWorkoutService workoutService;
    private final ProgressMapper progressMapper;

    /** Longest waiting first. */
    @Transactional(readOnly = true)
    public List<CheckInToReviewResponse> toReview(UUID coachId) {
        List<CheckIn> waiting = checkInRepository.findToReview(coachId);
        if (waiting.isEmpty()) return List.of();
        Map<UUID, Client> clients = clientRepository.findByCoachIdAndDeletedAtIsNull(coachId).stream()
                .collect(Collectors.toMap(Client::getId, Function.identity()));
        return waiting.stream().filter(c -> clients.containsKey(c.getClientId()))
                .map(c -> new CheckInToReviewResponse(c.getId(), c.getClientId(),
                        clients.get(c.getClientId()).getName(), c.getCheckInDate(), c.getCreatedAt()))
                .toList();
    }

    @Transactional(readOnly = true)
    public CheckInReviewResponse get(UUID checkInId, UUID coachId) {
        CheckIn checkIn = checkInRepository.findByIdAndCoachIdAndDeletedAtIsNull(checkInId, coachId)
                .orElseThrow(() -> NutriCoachException.notFound("Check-in not found"));
        UUID clientId = checkIn.getClientId();
        Client client = clientRepository.findByIdAndCoachIdAndDeletedAtIsNull(clientId, coachId)
                .orElseThrow(() -> NutriCoachException.notFound("Check-in not found"));

        LocalDate to = checkIn.getCheckInDate();
        Optional<CheckIn> previous = checkInRepository
                .findFirstByClientIdAndCoachIdAndCheckInDateBeforeAndDeletedAtIsNullOrderByCheckInDateDesc(
                        clientId, coachId, to);
        LocalDate from = previous.map(p -> p.getCheckInDate().plusDays(1))
                .orElse(to.minusDays(FIRST_PERIOD_DAYS - 1L));

        List<ClientPhotoResponse> photos = progressService.getPhotos(clientId, coachId);
        List<ClientPhotoResponse> now = newestSet(photos, d -> !d.isBefore(from) && !d.isAfter(to));
        return new CheckInReviewResponse(progressMapper.toResponse(checkIn), client.getName(), checkIn.getCreatedAt(),
                previous.map(CheckIn::getCheckInDate).orElse(null),
                previous.map(CheckIn::getAdherencePercent).orElse(null),
                from, weight(clientId, coachId, from, to),
                workoutService.doneBetween(clientId, coachId, from, to),
                now, now.isEmpty() ? List.of() : newestSet(photos, d -> d.isBefore(from)));
    }

    private Weight weight(UUID clientId, UUID coachId, LocalDate from, LocalDate to) {
        ProgressLog latest = weighedBy(clientId, coachId, to).orElse(null);
        if (latest == null) return null;
        ProgressLog before = latest.getLoggedDate().isBefore(from) ? null
                : weighedBy(clientId, coachId, from.minusDays(1)).orElse(null);
        return new Weight(latest.getWeightKg(), latest.getLoggedDate(),
                before == null ? null : before.getWeightKg(), before == null ? null : before.getLoggedDate());
    }

    private Optional<ProgressLog> weighedBy(UUID clientId, UUID coachId, LocalDate date) {
        return progressLogRepository
                .findFirstByClientIdAndCoachIdAndWeightKgIsNotNullAndLoggedDateLessThanEqualOrderByLoggedDateDesc(
                        clientId, coachId, date);
    }

    /** The photos of the latest day that matches. {@code photos} is sorted newest day first. */
    private static List<ClientPhotoResponse> newestSet(List<ClientPhotoResponse> photos, Predicate<LocalDate> matches) {
        return photos.stream().map(ClientPhotoResponse::loggedDate).filter(matches).findFirst()
                .map(day -> photos.stream().filter(p -> p.loggedDate().equals(day)).toList()).orElse(List.of());
    }
}
