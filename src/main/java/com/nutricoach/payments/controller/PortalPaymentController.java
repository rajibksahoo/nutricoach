package com.nutricoach.payments.controller;

import com.nutricoach.common.response.ApiResponse;
import com.nutricoach.common.security.SecurityUtils;
import com.nutricoach.payments.dto.MyPaymentsResponse;
import com.nutricoach.payments.service.PaymentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/portal/payments")
@RequiredArgsConstructor
@PreAuthorize("hasRole('CLIENT')")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Client Portal — Payments", description = "What I owe my coach, and how to pay it")
public class PortalPaymentController {

    private final PaymentService paymentService;
    private final SecurityUtils securityUtils;

    @GetMapping
    @Operation(summary = "Get my payments", description = "Open ones first, then paid ones, with the coach's UPI ID")
    public ResponseEntity<ApiResponse<MyPaymentsResponse>> getMyPayments() {
        return ResponseEntity.ok(ApiResponse.ok(paymentService.mine(
                securityUtils.getCurrentClientId(), securityUtils.getCurrentCoachIdFromToken())));
    }

    @PutMapping("/{paymentId}/reported")
    @Operation(summary = "Say I have paid", description = "Safe to repeat. The coach confirms it once it arrives.")
    public ResponseEntity<ApiResponse<Void>> reportMyPayment(@PathVariable UUID paymentId) {
        paymentService.report(paymentId, securityUtils.getCurrentClientId(), securityUtils.getCurrentCoachIdFromToken());
        return ResponseEntity.ok(ApiResponse.ok("Your coach will confirm it", null));
    }
}
