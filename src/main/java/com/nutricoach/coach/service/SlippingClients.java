package com.nutricoach.coach.service;

import com.nutricoach.client.entity.Client;
import com.nutricoach.client.repository.ClientRepository;
import com.nutricoach.library.repository.ClientWorkoutScheduleRepository;
import com.nutricoach.library.repository.ClientWorkoutScheduleRepository.WorkoutsPlanned;
import com.nutricoach.messaging.repository.MessageRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Active clients who started to miss workouts or went quiet, while there is still time to write to them. */
@Component
@RequiredArgsConstructor
class SlippingClients {

    private static final int DAYS = 7;
    private static final int MISSED_AT_LEAST = 2;
    private static final Duration AFTER_A_MESSAGE = Duration.ofDays(3);

    private final ClientRepository clientRepository;
    private final ClientWorkoutScheduleRepository scheduleRepository;
    private final MessageRepository messageRepository;

    /** @param message something to start the conversation with, for the coach to change */
    record Slipping(Client client, String title, String detail, Instant lastActive, String message) {}

    List<Slipping> find(UUID coachId, Collection<Client> clients, LocalDate today, ZoneId zone) {
        Set<UUID> justWritten = Set.copyOf(messageRepository.findClientsWrittenToSince(coachId, Instant.now().minus(AFTER_A_MESSAGE)));
        List<Client> active = clients.stream()
                .filter(c -> c.getStatus() == Client.Status.ACTIVE && !justWritten.contains(c.getId())).toList();
        if (active.isEmpty()) return List.of();

        Map<UUID, WorkoutsPlanned> workouts = scheduleRepository.countPlanned(coachId, today.minusDays(DAYS), today.minusDays(1))
                .stream().collect(Collectors.toMap(WorkoutsPlanned::getClientId, Function.identity()));
        Map<UUID, Instant> lastActive = clientRepository.findLastActivity(coachId).stream()
                .collect(Collectors.toMap(ClientRepository.LastActivity::getClientId, ClientRepository.LastActivity::getLastAt));

        return active.stream().map(c -> check(c, workouts.get(c.getId()), lastActive.get(c.getId()), today, zone))
                .filter(Objects::nonNull).toList();
    }

    private static Slipping check(Client c, WorkoutsPlanned workouts, Instant activity, LocalDate today, ZoneId zone) {
        // Someone who joined yesterday is not quiet yet.
        Instant since = activity == null || activity.isBefore(c.getCreatedAt()) ? c.getCreatedAt() : activity;
        long quiet = ChronoUnit.DAYS.between(since.atZone(zone).toLocalDate(), today);
        String firstName = c.getName().strip().split("\\s+")[0];

        long planned = workouts == null ? 0 : workouts.getPlanned();
        long missed = workouts == null ? 0 : planned - workouts.getDone();
        if (missed >= MISSED_AT_LEAST && missed * 2 >= planned) {
            String all = missed == planned ? "all " + planned : missed + " of " + planned;
            return new Slipping(c, "Missed " + all + " workouts in the last 7 days", lastActive(activity, quiet), since,
                    "Hi " + firstName + ", I saw you missed " + (missed == planned ? "your last " + planned : missed + " of your last " + planned)
                            + " workouts. How are you doing? If something is in the way, tell me and we'll change the plan to fit.");
        }
        if (quiet < DAYS) return null;
        return new Slipping(c, "Quiet for " + quiet + " days",
                activity == null ? "Nothing from them since they joined" : "No workout, food, check-in or message", since,
                "Hi " + firstName + ", " + (activity == null ? "I haven't heard from you yet." : "I haven't heard from you for a while.")
                        + " How are things going? Is there anything I can help with?");
    }

    private static String lastActive(Instant activity, long days) {
        if (activity == null) return "Nothing from them yet";
        return "Last active " + (days <= 0 ? "today" : days == 1 ? "yesterday" : days + " days ago");
    }
}
