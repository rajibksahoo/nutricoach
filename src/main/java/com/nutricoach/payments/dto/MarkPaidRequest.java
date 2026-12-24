package com.nutricoach.payments.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;

import java.time.LocalDate;

public record MarkPaidRequest(
        @NotNull(message = "The date it was paid is required")
        @PastOrPresent(message = "The date it was paid can't be in the future")
        LocalDate paidOn
) {}
