package com.nutricoach.habits.dto;

import com.nutricoach.habits.entity.ClientTask;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * @param startDate the day it was given to the client; earlier days were not missed
 * @param logs      the last two weeks, oldest first. Empty for a library template.
 * @param streak    days in a row a habit was reached, up to today or yesterday
 * @param done      for a task, whether it is finished
 */
public record TaskResponse(
        UUID id,
        ClientTask.Kind kind,
        String name,
        String details,
        BigDecimal targetValue,
        String unit,
        LocalDate dueDate,
        boolean remind,
        ClientTask.AutoSource autoSource,
        LocalDate startDate,
        List<TaskLogResponse> logs,
        int streak,
        boolean done
) {}
