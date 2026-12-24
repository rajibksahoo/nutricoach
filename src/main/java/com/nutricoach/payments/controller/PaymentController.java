package com.nutricoach.payments.controller;

import com.nutricoach.common.response.ApiResponse;
import com.nutricoach.common.security.SecurityUtils;
import com.nutricoach.payments.dto.MarkPaidRequest;
import com.nutricoach.payments.dto.PaymentResponse;
import com.nutricoach.payments.dto.PaymentsOverviewResponse;
import com.nutricoach.payments.dto.SavePaymentRequest;
import com.nutricoach.payments.service.PaymentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@PreAuthorize("hasRole('COACH')")
@Tag(name = "Client payments", description = "What clients owe the coach. They pay the coach's UPI ID directly.")
@SecurityRequirement(name = "bearerAuth")
public class PaymentController {

    private final PaymentService paymentService;
    private final SecurityUtils securityUtils;

    @GetMapping("/api/v1/payments")
    @Operation(summary = "Open payments of all my clients", description = "With what was received this month")
    public ResponseEntity<ApiResponse<PaymentsOverviewResponse>> getPayments() {
        return ResponseEntity.ok(ApiResponse.ok(paymentService.overview(securityUtils.getCurrentCoachId())));
    }

    @GetMapping("/api/v1/clients/{clientId}/payments")
    @Operation(summary = "A client's payments", description = "Open ones first, then paid ones")
    public ResponseEntity<ApiResponse<List<PaymentResponse>>> listClientPayments(@PathVariable UUID clientId) {
        return ResponseEntity.ok(ApiResponse.ok(
                paymentService.forClient(clientId, securityUtils.getCurrentCoachId())));
    }

    @PostMapping("/api/v1/clients/{clientId}/payments")
    @Operation(summary = "Ask a client for a payment",
            description = "With reminders on, the client is told now if it is due within 3 days")
    public ResponseEntity<ApiResponse<PaymentResponse>> createPayment(
            @PathVariable UUID clientId, @Valid @RequestBody SavePaymentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok("Payment added",
                paymentService.create(clientId, securityUtils.getCurrentCoachId(), request)));
    }

    @PutMapping("/api/v1/payments/{paymentId}")
    @Operation(summary = "Change an open payment")
    public ResponseEntity<ApiResponse<PaymentResponse>> updatePayment(
            @PathVariable UUID paymentId, @Valid @RequestBody SavePaymentRequest request) {
        return ResponseEntity.ok(ApiResponse.ok("Payment saved",
                paymentService.update(paymentId, securityUtils.getCurrentCoachId(), request)));
    }

    @DeleteMapping("/api/v1/payments/{paymentId}")
    @Operation(summary = "Remove an open payment", description = "Also ends its renewals. Soft delete.")
    public ResponseEntity<ApiResponse<Void>> deletePayment(@PathVariable UUID paymentId) {
        paymentService.delete(paymentId, securityUtils.getCurrentCoachId());
        return ResponseEntity.ok(ApiResponse.ok("Payment removed", null));
    }

    @PutMapping("/api/v1/payments/{paymentId}/paid")
    @Operation(summary = "Confirm a payment arrived", description = "Creates the next one if it repeats")
    public ResponseEntity<ApiResponse<PaymentResponse>> markPaid(
            @PathVariable UUID paymentId, @Valid @RequestBody MarkPaidRequest request) {
        return ResponseEntity.ok(ApiResponse.ok("Marked as paid",
                paymentService.markPaid(paymentId, securityUtils.getCurrentCoachId(), request.paidOn())));
    }

    @DeleteMapping("/api/v1/payments/{paymentId}/paid")
    @Operation(summary = "Undo marking a payment as paid", description = "Also takes back the renewal it created")
    public ResponseEntity<ApiResponse<PaymentResponse>> undoPaid(@PathVariable UUID paymentId) {
        return ResponseEntity.ok(ApiResponse.ok("Payment is open again",
                paymentService.undoPaid(paymentId, securityUtils.getCurrentCoachId())));
    }

    @DeleteMapping("/api/v1/payments/{paymentId}/reported")
    @Operation(summary = "Say a payment the client reported has not arrived", description = "Reminders start again")
    public ResponseEntity<ApiResponse<PaymentResponse>> clearReport(@PathVariable UUID paymentId) {
        return ResponseEntity.ok(ApiResponse.ok("Payment is open again",
                paymentService.clearReport(paymentId, securityUtils.getCurrentCoachId())));
    }
}
