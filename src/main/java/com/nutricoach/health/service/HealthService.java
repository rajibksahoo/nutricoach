package com.nutricoach.health.service;

import com.nutricoach.client.repository.ClientRepository;
import com.nutricoach.common.exception.NutriCoachException;
import com.nutricoach.habits.service.TaskService;
import com.nutricoach.health.dto.HealthDay;
import com.nutricoach.health.repository.ClientHealthDayRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Steps and sleep from the client's phone, and the habits they fill in. */
@Service
@RequiredArgsConstructor
public class HealthService {

    /** As far back as a phone may read without asking for more. */
    private static final int OLDEST_DAYS = 30;

    private final ClientHealthDayRepository healthRepository;
    private final ClientRepository clientRepository;
    private final TaskService taskService;

    @Transactional
    public void save(UUID clientId, UUID coachId, List<HealthDay> days) {
        requireClient(clientId, coachId);
        LocalDate today = LocalDate.now();
        for (HealthDay d : days) {
            if (d.date().isAfter(today.plusDays(1)) || d.date().isBefore(today.minusDays(OLDEST_DAYS))) {
                throw NutriCoachException.badRequest("You can only send the last " + OLDEST_DAYS + " days");
            }
            if (d.steps() == null && d.sleepMinutes() == null) continue;
            healthRepository.upsert(coachId, clientId, d.date(), d.steps(), d.sleepMinutes());
        }
        taskService.fillFromPhone(clientId, coachId, days);
    }

    /** Newest first. */
    @Transactional(readOnly = true)
    public List<HealthDay> list(UUID clientId, UUID coachId, int days) {
        requireClient(clientId, coachId);
        return healthRepository.findByCoachIdAndClientIdAndDayGreaterThanEqualOrderByDayDesc(
                        coachId, clientId, LocalDate.now().minusDays(Math.clamp(days, 1, 366) - 1L)).stream()
                .map(d -> new HealthDay(d.getDay(), d.getSteps(), d.getSleepMinutes())).toList();
    }

    /** Habits keep what was filled in: those are the client's log. */
    @Transactional
    public void deleteAll(UUID clientId, UUID coachId) {
        healthRepository.deleteAllOf(coachId, clientId);
    }

    private void requireClient(UUID clientId, UUID coachId) {
        clientRepository.findByIdAndCoachIdAndDeletedAtIsNull(clientId, coachId)
                .orElseThrow(() -> NutriCoachException.notFound("Client not found"));
    }
}
