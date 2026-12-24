package com.nutricoach.payments.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * What a client sees.
 *
 * @param upiId    left out when the coach has not added one
 * @param payments open ones first by due date, then paid ones, latest first
 */
public record MyPaymentsResponse(String payeeName, String upiId, List<MyPayment> payments) {

    /** @param upiLink a upi:// link with everything filled in, also what the QR code holds. Open payments only */
    public record MyPayment(
            UUID id,
            String name,
            long amountPaise,
            LocalDate dueOn,
            Integer repeatMonths,
            Instant reportedAt,
            LocalDate paidOn,
            String upiLink
    ) {}
}
