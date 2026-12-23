package com.nutricoach.habits.service;

import com.nutricoach.habits.dto.TaskLogResponse;
import com.nutricoach.habits.dto.TaskResponse;
import com.nutricoach.habits.entity.ClientTask;
import com.nutricoach.habits.entity.ClientTaskLog;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.time.LocalDate;
import java.util.List;

@Mapper(componentModel = "spring")
public interface TaskMapper {

    TaskResponse toResponse(ClientTask task, LocalDate startDate, List<TaskLogResponse> logs, int streak, boolean done);

    @Mapping(target = "date", source = "logDate")
    TaskLogResponse toResponse(ClientTaskLog log);
}
