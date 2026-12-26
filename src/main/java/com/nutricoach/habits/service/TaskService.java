package com.nutricoach.habits.service;

import com.nutricoach.client.repository.ClientRepository;
import com.nutricoach.common.exception.NutriCoachException;
import com.nutricoach.habits.dto.AssignTaskRequest;
import com.nutricoach.habits.dto.LogTaskRequest;
import com.nutricoach.habits.dto.SaveTaskRequest;
import com.nutricoach.habits.dto.TaskResponse;
import com.nutricoach.habits.entity.ClientTask;
import com.nutricoach.habits.entity.ClientTaskLog;
import com.nutricoach.habits.repository.ClientTaskLogRepository;
import com.nutricoach.habits.repository.ClientTaskRepository;
import com.nutricoach.health.dto.HealthDay;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** Daily habits and one-time tasks: the coach's library, what each client was given, and what they logged. */
@Service
@RequiredArgsConstructor
public class TaskService {

    /** How many days of logs a response carries. */
    private static final int LOG_DAYS = 14;
    /** The longest streak we count. */
    private static final int STREAK_DAYS = 365;
    /** How far back a client can still fill in a day. */
    static final int EDITABLE_DAYS = 7;

    private final ClientTaskRepository taskRepository;
    private final ClientTaskLogRepository logRepository;
    private final ClientRepository clientRepository;
    private final TaskMapper taskMapper;

    // ── Coach ────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<TaskResponse> library(UUID coachId) {
        return respond(coachId, taskRepository.findByCoachIdAndClientIdIsNullAndDeletedAtIsNullOrderByNameAsc(coachId));
    }

    /** With a null client this adds a template to the library. */
    @Transactional
    public TaskResponse create(UUID coachId, UUID clientId, SaveTaskRequest req) {
        if (clientId != null) requireClient(clientId, coachId);
        ClientTask task = ClientTask.builder().coachId(coachId).clientId(clientId).kind(req.kind()).build();
        return save(task, req);
    }

    @Transactional
    public TaskResponse update(UUID id, UUID coachId, SaveTaskRequest req) {
        ClientTask task = require(id, coachId);
        if (task.getKind() != req.kind()) {
            throw NutriCoachException.badRequest("A habit can't be turned into a task, or the other way round");
        }
        return save(task, req);
    }

    @Transactional
    public void delete(UUID id, UUID coachId) {
        ClientTask task = require(id, coachId);
        task.setDeletedAt(Instant.now());
        taskRepository.save(task);
    }

    /** Copies a library template to clients. Changing the template later leaves the copies alone. */
    @Transactional
    public int assign(UUID id, UUID coachId, AssignTaskRequest req) {
        ClientTask template = require(id, coachId);
        if (template.getClientId() != null) throw NutriCoachException.notFound("Habit or task not found");
        List<UUID> clients = req.clientIds().stream().distinct().toList();
        clients.forEach(clientId -> requireClient(clientId, coachId));
        taskRepository.saveAll(clients.stream().map(clientId -> ClientTask.builder()
                .coachId(coachId)
                .clientId(clientId)
                .kind(template.getKind())
                .name(template.getName())
                .details(template.getDetails())
                .targetValue(template.getTargetValue())
                .unit(template.getUnit())
                .dueDate(template.getKind() == ClientTask.Kind.TASK ? req.dueDate() : null)
                .remind(template.isRemind())
                .autoSource(template.getAutoSource())
                .build()).toList());
        return clients.size();
    }

    @Transactional(readOnly = true)
    public List<TaskResponse> forClient(UUID clientId, UUID coachId) {
        requireClient(clientId, coachId);
        return respond(coachId, taskRepository
                .findByCoachIdAndClientIdAndDeletedAtIsNullOrderByCreatedAtAsc(coachId, clientId));
    }

    // ── Client ───────────────────────────────────────────────────────────

    /** Records one day, replacing what was there. */
    @Transactional
    public TaskResponse log(UUID id, UUID clientId, UUID coachId, LogTaskRequest req) {
        ClientTask task = taskRepository.findByIdAndClientIdAndCoachIdAndDeletedAtIsNull(id, clientId, coachId)
                .orElseThrow(() -> NutriCoachException.notFound("Habit or task not found"));
        LocalDate today = LocalDate.now();
        if (req.date().isAfter(today.plusDays(1)) || req.date().isBefore(today.minusDays(EDITABLE_DAYS))) {
            throw NutriCoachException.badRequest("You can only log the last " + EDITABLE_DAYS + " days");
        }

        List<ClientTaskLog> logs = logRepository.findByCoachIdAndTaskId(coachId, id);
        if (task.getKind() == ClientTask.Kind.TASK) {
            // A task is finished once, on one day, so an earlier tick goes when it is changed.
            logs.forEach(l -> l.setDone(false));
        }
        ClientTaskLog log = logs.stream().filter(l -> l.getLogDate().equals(req.date())).findFirst()
                .orElseGet(() -> ClientTaskLog.builder()
                        .coachId(coachId).clientId(clientId).taskId(id).logDate(req.date()).build());
        if (task.getTargetValue() != null) {
            log.setValue(req.value());
            log.setDone(req.value() != null && req.value().compareTo(task.getTargetValue()) >= 0);
        } else {
            log.setValue(null);
            log.setDone(req.done());
        }
        logRepository.saveAndFlush(log);
        return respond(coachId, List.of(task)).getFirst();
    }

    /** Fills in habits the phone keeps track of. A higher number the client typed stays. */
    @Transactional
    public void fillFromPhone(UUID clientId, UUID coachId, List<HealthDay> days) {
        LocalDate oldest = LocalDate.now().minusDays(EDITABLE_DAYS);
        for (ClientTask task : taskRepository.findByCoachIdAndClientIdAndDeletedAtIsNullOrderByCreatedAtAsc(coachId, clientId)) {
            if (task.getAutoSource() == null) continue;
            LocalDate start = task.getCreatedAt().atZone(ZoneId.systemDefault()).toLocalDate();
            Map<LocalDate, ClientTaskLog> logs = logRepository.findByCoachIdAndTaskId(coachId, task.getId()).stream()
                    .collect(Collectors.toMap(ClientTaskLog::getLogDate, l -> l, (a, b) -> a, HashMap::new));
            for (HealthDay day : days) {
                BigDecimal value = fromPhone(task.getAutoSource(), day);
                if (value == null || value.signum() == 0 || day.date().isBefore(oldest) || day.date().isBefore(start)) continue;
                ClientTaskLog log = logs.computeIfAbsent(day.date(), date -> ClientTaskLog.builder()
                        .coachId(coachId).clientId(clientId).taskId(task.getId()).logDate(date).build());
                if (log.getValue() != null && log.getValue().compareTo(value) >= 0) continue;
                log.setValue(value);
                log.setDone(value.compareTo(task.getTargetValue()) >= 0);
                logRepository.save(log);
            }
        }
    }

    private static BigDecimal fromPhone(ClientTask.AutoSource source, HealthDay day) {
        return switch (source) {
            case STEPS -> day.steps() == null ? null : BigDecimal.valueOf(day.steps());
            case SLEEP -> day.sleepMinutes() == null ? null
                    : BigDecimal.valueOf(day.sleepMinutes()).divide(BigDecimal.valueOf(60), 1, RoundingMode.HALF_UP);
        };
    }

    // ─────────────────────────────────────────────────────────────────────

    private TaskResponse save(ClientTask task, SaveTaskRequest req) {
        boolean habit = req.kind() == ClientTask.Kind.HABIT;
        task.setName(req.name().strip());
        task.setDetails(StringUtils.hasText(req.details()) ? req.details().strip() : null);
        task.setTargetValue(habit ? req.targetValue() : null);
        task.setUnit(habit && req.targetValue() != null && StringUtils.hasText(req.unit()) ? req.unit().strip() : null);
        task.setAutoSource(habit && req.targetValue() != null ? req.autoSource() : null);
        if (task.getAutoSource() != null) task.setUnit(task.getAutoSource() == ClientTask.AutoSource.STEPS ? "steps" : "hours");
        task.setDueDate(habit ? null : req.dueDate());
        task.setRemind(req.remind());
        return respond(task.getCoachId(), List.of(taskRepository.saveAndFlush(task))).getFirst();
    }

    /** Adds the logs to many tasks with a single query. */
    private List<TaskResponse> respond(UUID coachId, List<ClientTask> tasks) {
        LocalDate today = LocalDate.now();
        List<UUID> given = tasks.stream().filter(t -> t.getClientId() != null).map(ClientTask::getId).toList();
        Map<UUID, List<ClientTaskLog>> logs = given.isEmpty() ? Map.of() : logRepository
                .findByCoachIdAndTaskIdInAndLogDateGreaterThanEqualOrderByLogDateAsc(
                        coachId, given, today.minusDays(STREAK_DAYS))
                .stream().collect(Collectors.groupingBy(ClientTaskLog::getTaskId));
        LocalDate firstShown = today.minusDays(LOG_DAYS - 1);
        return tasks.stream().map(task -> {
            List<ClientTaskLog> all = logs.getOrDefault(task.getId(), List.of());
            boolean habit = task.getKind() == ClientTask.Kind.HABIT;
            return taskMapper.toResponse(task,
                    task.getCreatedAt().atZone(ZoneId.systemDefault()).toLocalDate(),
                    all.stream().filter(l -> !l.getLogDate().isBefore(firstShown)).map(taskMapper::toResponse).toList(),
                    habit ? streak(all, today) : 0,
                    !habit && all.stream().anyMatch(ClientTaskLog::isDone));
        }).toList();
    }

    /** Today still counts as open, so a streak only ends once yesterday was missed too. */
    private static int streak(List<ClientTaskLog> logs, LocalDate today) {
        Set<LocalDate> done = logs.stream().filter(ClientTaskLog::isDone)
                .map(ClientTaskLog::getLogDate).collect(Collectors.toSet());
        LocalDate day = done.contains(today) ? today : today.minusDays(1);
        int streak = 0;
        while (done.contains(day)) {
            streak++;
            day = day.minusDays(1);
        }
        return streak;
    }

    private ClientTask require(UUID id, UUID coachId) {
        return taskRepository.findByIdAndCoachIdAndDeletedAtIsNull(id, coachId)
                .orElseThrow(() -> NutriCoachException.notFound("Habit or task not found"));
    }

    private void requireClient(UUID clientId, UUID coachId) {
        clientRepository.findByIdAndCoachIdAndDeletedAtIsNull(clientId, coachId)
                .orElseThrow(() -> NutriCoachException.notFound("Client not found"));
    }
}
