package com.nutricoach.habits.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record TaskLogResponse(LocalDate date, BigDecimal value, boolean done) {}
