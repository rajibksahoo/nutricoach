package com.nutricoach.billing;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nutricoach.AbstractIntegrationTest;
import com.nutricoach.billing.entity.Invoice;
import com.nutricoach.billing.entity.Subscription;
import com.nutricoach.billing.repository.InvoiceRepository;
import com.nutricoach.billing.repository.SubscriptionRepository;
import com.nutricoach.client.repository.ClientRepository;
import com.nutricoach.coach.entity.Coach;
import com.nutricoach.coach.repository.CoachRepository;
import com.nutricoach.common.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * What a coach is charged, invoiced and allowed to do as a subscription moves
 * through trial, payment, plan change, renewal, cancellation and lapse.
 */
class BillingLifecycleIntegrationTest extends AbstractIntegrationTest {

    private static final String PHONE_A = "9200000011";
    private static final String PHONE_B = "9200000012";

    /** ₹999 + 18% GST, which is what the Razorpay plan must charge. */
    private static final int STARTER_GROSS = 117_882;

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired CoachRepository coachRepository;
    @Autowired ClientRepository clientRepository;
    @Autowired SubscriptionRepository subscriptionRepository;
    @Autowired InvoiceRepository invoiceRepository;
    @Autowired JwtService jwtService;

    private Coach coach;

    @BeforeEach
    void setup() {
        coach = freshCoach(PHONE_A);
    }

    // ── Invoices ──────────────────────────────────────────────────────────────

    @Test
    void invoiceNumbers_areUniqueAcrossCoaches() throws Exception {
        Coach other = freshCoach(PHONE_B);

        charge(subscribe(coach, "STARTER"), STARTER_GROSS).andExpect(status().isOk());
        charge(subscribe(other, "STARTER"), STARTER_GROSS).andExpect(status().isOk());

        String first = invoicesOf(coach).get(0).getInvoiceNumber();
        String second = invoicesOf(other).get(0).getInvoiceNumber();
        assertThat(second).isNotEqualTo(first);
        assertThat(serial(second)).isEqualTo(serial(first) + 1);
    }

    @Test
    void invoice_splitsGstOutOfTheAmountCharged() throws Exception {
        charge(subscribe(coach, "STARTER"), STARTER_GROSS).andExpect(status().isOk());

        Invoice invoice = invoicesOf(coach).get(0);
        assertThat(invoice.getAmountPaise()).isEqualTo(STARTER_GROSS);
        assertThat(invoice.getGstAmountPaise()).isEqualTo(17_982);
    }

    // ── Changing plan ─────────────────────────────────────────────────────────

    @Test
    void abandonedPlanChange_leavesThePaidPlanAloneAndCancellable() throws Exception {
        String paid = activeSubscription(coach, "STARTER", inDays(20));

        subscribe(coach, "PROFESSIONAL"); // checkout opened, never paid

        assertThat(statusOf(paid)).isEqualTo(Subscription.Status.ACTIVE);
        billingStatus(coach)
                .andExpect(jsonPath("$.data.status").value("ACTIVE"))
                .andExpect(jsonPath("$.data.tier").value("STARTER"))
                .andExpect(jsonPath("$.data.activeSubscription.razorpaySubscriptionId").value(paid));

        cancel(coach).andExpect(status().isOk());
        assertThat(statusOf(paid)).isEqualTo(Subscription.Status.CANCELLED);
    }

    @Test
    void planChange_survivesTheOldPlansLateCancelledAndHaltedWebhooks() throws Exception {
        String old = activeSubscription(coach, "STARTER", inDays(20));
        String next = activeSubscription(coach, "PROFESSIONAL", inDays(30));

        assertThat(statusOf(old)).isEqualTo(Subscription.Status.CANCELLED);

        // Razorpay confirms the old plan's end at its own cycle end, weeks later.
        event("subscription.cancelled", old).andExpect(status().isOk());
        event("subscription.halted", old).andExpect(status().isOk());

        billingStatus(coach)
                .andExpect(jsonPath("$.data.status").value("ACTIVE"))
                .andExpect(jsonPath("$.data.tier").value("PROFESSIONAL"))
                .andExpect(jsonPath("$.data.activeSubscription.razorpaySubscriptionId").value(next));
    }

    @Test
    void lateActivatedWebhook_doesNotReviveACancelledPlan() throws Exception {
        String old = activeSubscription(coach, "STARTER", inDays(20));
        activeSubscription(coach, "PROFESSIONAL", inDays(30));

        activate(old, inDays(20)).andExpect(status().isOk());

        billingStatus(coach).andExpect(jsonPath("$.data.tier").value("PROFESSIONAL"));
        assertThat(statusOf(old)).isEqualTo(Subscription.Status.CANCELLED);
    }

    // ── What a lapsed coach can do ────────────────────────────────────────────

    @Test
    void liveTrial_canAddClients() throws Exception {
        addClient(coach).andExpect(status().isCreated());
        billingStatus(coach).andExpect(jsonPath("$.data.accessActive").value(true));
    }

    @Test
    void expiredTrial_isReadOnlyForGrowthFeatures() throws Exception {
        coach.setTrialEndsAt(Instant.now().minusSeconds(60));
        coachRepository.save(coach);

        assertLapsed(coach);
        // Existing data stays reachable, and so does the way to pay.
        mockMvc.perform(get("/api/v1/clients").header("Authorization", bearer(coach)))
                .andExpect(status().isOk());
        activeSubscription(coach, "STARTER", inDays(30));
        addClient(coach).andExpect(status().isCreated());
    }

    @Test
    void cancelledPlan_keepsAccessUntilThePaidPeriodEnds() throws Exception {
        String sub = activeSubscription(coach, "PROFESSIONAL", inDays(10));
        cancel(coach).andExpect(status().isOk());

        billingStatus(coach)
                .andExpect(jsonPath("$.data.status").value("CANCELLED"))
                .andExpect(jsonPath("$.data.accessActive").value(true));
        addClient(coach).andExpect(status().isCreated());

        Subscription ended = subscriptionRepository.findByRazorpaySubscriptionId(sub).orElseThrow();
        ended.setCurrentPeriodEnd(Instant.now().minusSeconds(60));
        subscriptionRepository.save(ended);

        assertLapsed(coach);
    }

    @Test
    void renewal_movesThePaidPeriodForward() throws Exception {
        String sub = activeSubscription(coach, "STARTER", Instant.now().minusSeconds(60));
        Instant renewedUntil = inDays(30);

        charge(sub, STARTER_GROSS, renewedUntil).andExpect(status().isOk());

        // Cancelling after a renewal must honour the renewed month, not the first.
        cancel(coach).andExpect(status().isOk());
        addClient(coach).andExpect(status().isCreated());
        assertThat(subscriptionRepository.findByRazorpaySubscriptionId(sub).orElseThrow()
                .getCurrentPeriodEnd().getEpochSecond()).isEqualTo(renewedUntil.getEpochSecond());
    }

    @Test
    void failedPayments_lapseAccess() throws Exception {
        String sub = activeSubscription(coach, "PROFESSIONAL", inDays(30));
        event("subscription.halted", sub).andExpect(status().isOk());

        billingStatus(coach).andExpect(jsonPath("$.data.status").value("PAST_DUE"));
        assertLapsed(coach);
    }

    // ── Webhook robustness ────────────────────────────────────────────────────

    /** Razorpay disables a webhook that keeps failing, so an unrelated event must be accepted. */
    @Test
    void eventWithoutASubscription_isAcknowledged() throws Exception {
        mockMvc.perform(post("/api/v1/billing/webhook").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"event\":\"payment.captured\",\"payload\":{\"payment\":{\"entity\":{\"id\":\"pay_x\"}}}}"))
                .andExpect(status().isOk());
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private void assertLapsed(Coach c) throws Exception {
        billingStatus(c).andExpect(jsonPath("$.data.accessActive").value(false));
        addClient(c).andExpect(status().isPaymentRequired());
        mockMvc.perform(post("/api/v1/ai/meal-plans/generate")
                        .header("Authorization", bearer(c))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("clientId", UUID.randomUUID()))))
                .andExpect(status().isPaymentRequired());
    }

    private Coach freshCoach(String phone) {
        coachRepository.findByPhone(phone).ifPresent(existing -> {
            invoiceRepository.deleteAll(invoicesOf(existing));
            subscriptionRepository.deleteAll(subscriptionRepository.findByCoachIdOrderByCreatedAtDesc(existing.getId()));
            clientRepository.deleteAll(clientRepository.findAllByCoachId(existing.getId()));
            coachRepository.delete(existing);
        });
        return coachRepository.save(Coach.builder()
                .phone(phone).name("Lifecycle Coach").trialEndsAt(inDays(14)).build());
    }

    /** Opens checkout and returns the Razorpay subscription id. */
    private String subscribe(Coach c, String tier) throws Exception {
        String body = mockMvc.perform(post("/api/v1/billing/subscribe")
                        .header("Authorization", bearer(c))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("planTier", tier))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).at("/data/activeSubscription/razorpaySubscriptionId").asText();
    }

    private String activeSubscription(Coach c, String tier, Instant periodEnd) throws Exception {
        String id = subscribe(c, tier);
        activate(id, periodEnd).andExpect(status().isOk());
        return id;
    }

    private ResultActions activate(String subId, Instant periodEnd) throws Exception {
        return webhook("""
                {"event":"subscription.activated","payload":{"subscription":{"entity":
                  {"id":"%s","plan_id":"p","current_start":%d,"current_end":%d}}}}
                """.formatted(subId, periodEnd.minus(Duration.ofDays(30)).getEpochSecond(), periodEnd.getEpochSecond()));
    }

    private ResultActions charge(String subId, int amountPaise) throws Exception {
        return charge(subId, amountPaise, inDays(30));
    }

    private ResultActions charge(String subId, int amountPaise, Instant periodEnd) throws Exception {
        return webhook("""
                {"event":"subscription.charged","payload":{
                  "subscription":{"entity":{"id":"%s","current_start":%d,"current_end":%d}},
                  "payment":{"entity":{"id":"pay_%s","amount":%d}}}}
                """.formatted(subId, periodEnd.minus(Duration.ofDays(30)).getEpochSecond(), periodEnd.getEpochSecond(),
                UUID.randomUUID().toString().substring(0, 12), amountPaise));
    }

    private ResultActions event(String type, String subId) throws Exception {
        return webhook("{\"event\":\"%s\",\"payload\":{\"subscription\":{\"entity\":{\"id\":\"%s\"}}}}"
                .formatted(type, subId));
    }

    private ResultActions webhook(String payload) throws Exception {
        return mockMvc.perform(post("/api/v1/billing/webhook")
                .contentType(MediaType.APPLICATION_JSON).content(payload));
    }

    private ResultActions billingStatus(Coach c) throws Exception {
        return mockMvc.perform(get("/api/v1/billing/status").header("Authorization", bearer(c)))
                .andExpect(status().isOk());
    }

    private ResultActions cancel(Coach c) throws Exception {
        return mockMvc.perform(delete("/api/v1/billing/cancel").header("Authorization", bearer(c)));
    }

    private ResultActions addClient(Coach c) throws Exception {
        String phone = "92" + String.format("%08d", (int) (Math.random() * 100_000_000));
        return mockMvc.perform(post("/api/v1/clients")
                .header("Authorization", bearer(c))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("phone", phone, "name", "Lifecycle Client"))));
    }

    private Subscription.Status statusOf(String subId) {
        return subscriptionRepository.findByRazorpaySubscriptionId(subId).orElseThrow().getStatus();
    }

    private List<Invoice> invoicesOf(Coach c) {
        return invoiceRepository.findByCoachIdOrderByInvoiceDateDesc(c.getId());
    }

    private static int serial(String invoiceNumber) {
        return Integer.parseInt(invoiceNumber.substring(invoiceNumber.lastIndexOf('-') + 1));
    }

    private String bearer(Coach c) {
        return "Bearer " + jwtService.generateToken(c.getPhone(), c.getId(), "ROLE_COACH");
    }

    private static Instant inDays(int days) {
        return Instant.now().plus(Duration.ofDays(days));
    }
}
