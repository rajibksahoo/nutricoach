package com.nutricoach.billing.controller;

import com.nutricoach.billing.service.BillingService;
import com.nutricoach.billing.service.RazorpayService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.json.JSONObject;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;

@Slf4j
@RestController
@RequestMapping("/api/v1/billing/webhook")
@RequiredArgsConstructor
@Tag(name = "Billing", description = "Razorpay subscription management")
public class WebhookController {

    private final BillingService billingService;
    private final RazorpayService razorpayService;

    @PostMapping
    @Operation(summary = "Razorpay webhook receiver", description = "Handles subscription lifecycle events from Razorpay. No auth required — verified via HMAC-SHA256 signature.")
    public ResponseEntity<Void> handleWebhook(
            @RequestBody String payload,
            @RequestHeader(value = "X-Razorpay-Signature", required = false) String signature) {

        if (!razorpayService.verifyWebhookSignature(payload, signature)) {
            log.warn("Razorpay webhook signature mismatch — rejecting");
            return ResponseEntity.status(400).build();
        }

        try {
            JSONObject event = new JSONObject(payload);
            String eventType = event.getString("event");
            JSONObject subscription = event.getJSONObject("payload").optJSONObject("subscription");
            if (subscription == null) {
                // Not ours to handle. Must still be a 200: Razorpay disables a webhook that keeps failing.
                log.debug("Ignoring Razorpay event without a subscription: {}", eventType);
                return ResponseEntity.ok().build();
            }
            JSONObject entity = subscription.getJSONObject("entity");
            Instant periodStart = epochOrNull(entity, "current_start");
            Instant periodEnd   = epochOrNull(entity, "current_end");

            log.info("Razorpay webhook: {}", eventType);

            switch (eventType) {
                case "subscription.authenticated" ->
                        billingService.handleSubscriptionAuthenticated(entity.getString("id"));

                case "subscription.activated" -> {
                    String subId        = entity.getString("id");
                    billingService.handleSubscriptionActivated(subId, entity.optString("plan_id"), periodStart, periodEnd);
                }
                case "subscription.charged" -> {
                    String subId = entity.getString("id");
                    JSONObject payment = event.getJSONObject("payload")
                            .getJSONObject("payment")
                            .getJSONObject("entity");
                    billingService.handlePaymentCaptured(payment.getString("id"), subId, payment.getInt("amount"),
                            periodStart, periodEnd);
                }
                case "subscription.cancelled" ->
                        billingService.handleSubscriptionCancelled(entity.getString("id"));

                case "subscription.halted" ->
                        billingService.handleSubscriptionHalted(entity.getString("id"));

                default -> log.debug("Unhandled Razorpay event: {}", eventType);
            }
        } catch (Exception e) {
            log.error("Error processing Razorpay webhook", e);
            return ResponseEntity.status(500).build();
        }

        return ResponseEntity.ok().build();
    }

    private static Instant epochOrNull(JSONObject entity, String field) {
        long seconds = entity.optLong(field, 0);
        return seconds > 0 ? Instant.ofEpochSecond(seconds) : null;
    }
}
