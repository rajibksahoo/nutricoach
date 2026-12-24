package com.nutricoach.payments.dto;

import java.util.List;

/** @param open everything not paid yet, earliest due date first */
public record PaymentsOverviewResponse(String upiId, long receivedThisMonthPaise, List<PaymentResponse> open) {}
