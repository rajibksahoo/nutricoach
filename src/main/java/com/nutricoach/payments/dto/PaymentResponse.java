package com.nutricoach.payments.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * @param repeatMonths left out when it is paid once
 * @param reportedAt   when the client said they paid
 * @param paidOn       set once the coach has confirmed it
 */
public record PaymentResponse(
        UUID id,
        UUID clientId,
        String clientName,
        String name,
        long amountPaise,
        LocalDate dueOn,
        Integer repeatMonths,
        boolean remind,
        Instant reportedAt,
        LocalDate paidOn
) {}
