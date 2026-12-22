package com.nutricoach.billing.service;

import com.nutricoach.billing.dto.BillingStatusResponse;
import com.nutricoach.billing.entity.Invoice;
import com.nutricoach.billing.entity.Subscription;
import com.nutricoach.billing.repository.InvoiceRepository;
import com.nutricoach.billing.repository.SubscriptionRepository;
import com.nutricoach.coach.entity.Coach;
import com.nutricoach.coach.repository.CoachRepository;
import com.nutricoach.common.exception.NutriCoachException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class BillingService {

    private final CoachRepository coachRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final InvoiceRepository invoiceRepository;
    private final RazorpayService razorpayService;
    private final SubscriptionGate subscriptionGate;

    private static final int GST_RATE_PERCENT = 18;

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    // Prices in paise (INR × 100), before GST. The Razorpay plans must charge these plus 18%.
    private static final java.util.Map<Subscription.PlanTier, Integer> PRICES = java.util.Map.of(
            Subscription.PlanTier.STARTER,      99_900,
            Subscription.PlanTier.PROFESSIONAL, 249_900,
            Subscription.PlanTier.ENTERPRISE,   499_900
    );

    @Transactional
    public BillingStatusResponse subscribe(UUID coachId, Subscription.PlanTier tier) {
        Coach coach = requireCoach(coachId);

        // Any plan already being paid for stays untouched until the new one activates
        // (see handleSubscriptionActivated): the coach may still abandon checkout.

        // Create Razorpay customer (idempotent)
        String customerId = razorpayService.ensureCustomer(coach);
        if (coach.getRazorpayCustomerId() == null) {
            coach.setRazorpayCustomerId(customerId);
            coachRepository.save(coach);
        }

        // Create Razorpay subscription
        Instant startsAt = deferredStart(currentSubscription(coachId), tier);
        String[] result = razorpayService.createSubscription(customerId, tier, startsAt);
        String razorpaySubId = result[0];
        String checkoutUrl   = result[1];

        int amountPaise = PRICES.get(tier);

        Subscription sub = subscriptionRepository.save(Subscription.builder()
                .coachId(coachId)
                .planTier(tier)
                .status(Subscription.Status.TRIAL) // pending payment — becomes ACTIVE on webhook
                .razorpaySubscriptionId(razorpaySubId)
                .amountPaise(amountPaise)
                .currentPeriodStart(startsAt)
                .build());

        return buildStatus(coach, sub, checkoutUrl);
    }

    @Transactional
    public BillingStatusResponse cancel(UUID coachId) {
        List<Subscription> live = subscriptionRepository.findByCoachIdAndStatusIn(
                coachId, List.of(Subscription.Status.ACTIVE, Subscription.Status.SCHEDULED));
        if (live.isEmpty()) {
            throw NutriCoachException.badRequest("No active subscription to cancel");
        }
        Subscription sub = currentSubscription(coachId);

        // All of them: "cancel" must never leave something billing.
        live.forEach(this::cancelForGood);

        Coach coach = requireCoach(coachId);
        coach.setSubscriptionStatus(Coach.SubscriptionStatus.CANCELLED);
        coachRepository.save(coach);

        return buildStatus(coach, sub, null);
    }

    @Transactional(readOnly = true)
    public BillingStatusResponse getStatus(UUID coachId) {
        Coach coach = requireCoach(coachId);
        Subscription sub = currentSubscription(coachId);
        return buildStatus(coach, sub, null);
    }

    // ── Webhook handlers ─────────────────────────────────────────────────────

    /**
     * The coach has authorised a subscription that has not started. For a deferred plan change
     * this is the moment the current plan must stop renewing, or both would bill on the same day.
     *
     * <p>A Razorpay failure here propagates on purpose: the 500 makes Razorpay redeliver the event.
     */
    @Transactional
    public void handleSubscriptionAuthenticated(String razorpaySubId) {
        subscriptionRepository.findByRazorpaySubscriptionId(razorpaySubId)
                // No start date means it starts on payment, which the activated event reports.
                .filter(sub -> sub.getStatus() == Subscription.Status.TRIAL && sub.getCurrentPeriodStart() != null)
                .ifPresent(sub -> {
                    for (Subscription other : subscriptionRepository.findByCoachIdAndStatusIn(sub.getCoachId(),
                            List.of(Subscription.Status.ACTIVE, Subscription.Status.SCHEDULED))) {
                        if (other.getStatus() == Subscription.Status.SCHEDULED) {
                            cancelForGood(other);
                        } else if (other.getCancelledAt() == null) {
                            razorpayService.cancelSubscription(other.getRazorpaySubscriptionId(), true);
                            other.setCancelledAt(Instant.now());
                            subscriptionRepository.save(other);
                        }
                    }
                    sub.setStatus(Subscription.Status.SCHEDULED);
                    subscriptionRepository.save(sub);
                    log.info("Coach {} moves to {} on {}", sub.getCoachId(), sub.getPlanTier(), sub.getCurrentPeriodStart());
                });
    }

    @Transactional
    public void handleSubscriptionActivated(String razorpaySubId, String planId, Instant periodStart, Instant periodEnd) {
        subscriptionRepository.findByRazorpaySubscriptionId(razorpaySubId).ifPresent(sub -> {
            if (sub.getStatus() == Subscription.Status.CANCELLED) {
                log.warn("Ignoring late activation of cancelled subscription {}", razorpaySubId);
                return;
            }
            sub.setStatus(Subscription.Status.ACTIVE);
            applyPeriod(sub, periodStart, periodEnd);
            subscriptionRepository.save(sub);
            retireOtherSubscriptions(sub);

            coachRepository.findById(sub.getCoachId()).ifPresent(coach -> {
                coach.setSubscriptionTier(toCoachTier(sub.getPlanTier()));
                coach.setSubscriptionStatus(Coach.SubscriptionStatus.ACTIVE);
                coachRepository.save(coach);
                log.info("Coach {} subscription activated: {}", coach.getId(), sub.getPlanTier());
            });
        });
    }

    @Transactional
    public void handlePaymentCaptured(String razorpayPaymentId, String razorpaySubId, int amountPaise,
                                      Instant periodStart, Instant periodEnd) {
        // Idempotency: skip if already processed
        if (invoiceRepository.findByRazorpayPaymentId(razorpayPaymentId).isPresent()) return;

        subscriptionRepository.findByRazorpaySubscriptionId(razorpaySubId).ifPresent(sub -> {
            // A renewal's charge carries the new period; without it a coach who cancels
            // later would be judged against the first month they ever paid for.
            applyPeriod(sub, periodStart, periodEnd);
            subscriptionRepository.save(sub);

            int gstPaise = gstIncludedIn(amountPaise);
            if (amountPaise - gstPaise != sub.getAmountPaise()) {
                log.error("Razorpay charged {} paise for {}, expected {} plus {}% GST. Check the plan's price.",
                        amountPaise, sub.getPlanTier(), sub.getAmountPaise(), GST_RATE_PERCENT);
            }

            LocalDate today = LocalDate.now(IST);
            String invoiceNumber = "NC-%d-%04d".formatted(
                    today.getYear(), invoiceRepository.nextInvoiceNumber(today.getYear()));

            invoiceRepository.save(Invoice.builder()
                    .coachId(sub.getCoachId())
                    .subscriptionId(sub.getId())
                    .razorpayPaymentId(razorpayPaymentId)
                    .invoiceNumber(invoiceNumber)
                    .amountPaise(amountPaise)
                    .gstAmountPaise(gstPaise)
                    .status(Invoice.Status.PAID)
                    .invoiceDate(today)
                    .build());

            log.info("Invoice {} created for coach {} — ₹{}", invoiceNumber, sub.getCoachId(), amountPaise / 100);
        });
    }

    @Transactional
    public void handleSubscriptionCancelled(String razorpaySubId) {
        subscriptionRepository.findByRazorpaySubscriptionId(razorpaySubId).ifPresent(sub -> {
            markCancelled(sub);
            // An old plan ending after a plan change, or just before the scheduled one starts.
            if (hasSubscription(sub.getCoachId(), Subscription.Status.ACTIVE, Subscription.Status.SCHEDULED)) return;

            coachRepository.findById(sub.getCoachId()).ifPresent(coach -> {
                coach.setSubscriptionStatus(Coach.SubscriptionStatus.CANCELLED);
                coachRepository.save(coach);
            });
        });
    }

    @Transactional
    public void handleSubscriptionHalted(String razorpaySubId) {
        subscriptionRepository.findByRazorpaySubscriptionId(razorpaySubId).ifPresent(sub -> {
            if (sub.getStatus() == Subscription.Status.CANCELLED) return;
            sub.setStatus(Subscription.Status.PAST_DUE);
            subscriptionRepository.save(sub);
            if (hasSubscription(sub.getCoachId(), Subscription.Status.ACTIVE)) return;

            coachRepository.findById(sub.getCoachId()).ifPresent(coach -> {
                coach.setSubscriptionStatus(Coach.SubscriptionStatus.PAST_DUE);
                coachRepository.save(coach);
            });
        });
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    /**
     * The subscription that describes the coach right now: the one being paid for,
     * else the last one that was. An unpaid checkout only counts if there is nothing else.
     */
    private Subscription currentSubscription(UUID coachId) {
        List<Subscription> newestFirst = subscriptionRepository.findByCoachIdOrderByCreatedAtDesc(coachId);
        return newestFirst.stream().filter(s -> s.getStatus() == Subscription.Status.ACTIVE).findFirst()
                // A period end means it was actually in force, unlike a checkout or a scheduled change.
                .or(() -> newestFirst.stream().filter(s -> s.getCurrentPeriodEnd() != null).findFirst())
                .or(() -> newestFirst.stream().findFirst())
                .orElse(null);
    }

    /**
     * When a newly chosen plan should start: the end of the paid period unless it is an upgrade,
     * so nobody loses days they have paid for. Null means as soon as it is paid.
     */
    private static Instant deferredStart(Subscription current, Subscription.PlanTier chosen) {
        if (current == null || current.getStatus() != Subscription.Status.ACTIVE) return null;
        boolean upgrade = chosen.compareTo(current.getPlanTier()) > 0; // tiers are declared cheapest first
        Instant paidUntil = current.getCurrentPeriodEnd();
        return upgrade || paidUntil == null || !paidUntil.isAfter(Instant.now()) ? null : paidUntil;
    }

    /** The new plan is paid for, so stop the one it replaces from renewing. */
    private void retireOtherSubscriptions(Subscription paid) {
        // Razorpay can repeat "activated" for a plan already in its last period. It is the one
        // being replaced, so it must not take the scheduled change down with it.
        if (paid.getCancelledAt() != null) return;

        subscriptionRepository.findByCoachIdAndStatusIn(paid.getCoachId(), List.of(
                        Subscription.Status.ACTIVE, Subscription.Status.PAST_DUE, Subscription.Status.SCHEDULED)).stream()
                .filter(other -> !other.getId().equals(paid.getId()))
                .forEach(other -> {
                    try {
                        cancelForGood(other);
                    } catch (RuntimeException e) {
                        // The coach has paid, so activation must not fail with this. Leaving the
                        // old row as it is keeps it visible and lets the coach's Cancel reach it.
                        log.error("Subscription {} was replaced by {} but could not be cancelled; "
                                        + "cancel it in Razorpay or the coach is billed twice",
                                other.getRazorpaySubscriptionId(), paid.getRazorpaySubscriptionId(), e);
                    }
                });
    }

    private boolean hasSubscription(UUID coachId, Subscription.Status... statuses) {
        return !subscriptionRepository.findByCoachIdAndStatusIn(coachId, List.of(statuses)).isEmpty();
    }

    /** Stops all future billing. An active plan keeps the period already paid for. */
    private void cancelForGood(Subscription sub) {
        boolean active = sub.getStatus() == Subscription.Status.ACTIVE;
        boolean alreadyEnding = active && sub.getCancelledAt() != null;
        if (!alreadyEnding) razorpayService.cancelSubscription(sub.getRazorpaySubscriptionId(), active);
        markCancelled(sub);
    }

    private void markCancelled(Subscription sub) {
        sub.setStatus(Subscription.Status.CANCELLED);
        if (sub.getCancelledAt() == null) sub.setCancelledAt(Instant.now());
        subscriptionRepository.save(sub);
    }

    private static void applyPeriod(Subscription sub, Instant start, Instant end) {
        if (start != null) sub.setCurrentPeriodStart(start);
        if (end != null) sub.setCurrentPeriodEnd(end);
    }

    /** Razorpay charges the GST-inclusive price, so the tax is a share of it, not an addition to it. */
    private static int gstIncludedIn(int grossPaise) {
        return (int) Math.round((double) grossPaise * GST_RATE_PERCENT / (100 + GST_RATE_PERCENT));
    }

    private BillingStatusResponse buildStatus(Coach coach, Subscription sub, String checkoutUrl) {
        BillingStatusResponse.ActiveSubscription activeSub = sub == null ? null :
                new BillingStatusResponse.ActiveSubscription(
                        sub.getId(), sub.getPlanTier(), sub.getStatus(),
                        sub.getRazorpaySubscriptionId(), checkoutUrl,
                        sub.getCurrentPeriodStart(), sub.getCurrentPeriodEnd());

        BillingStatusResponse.ScheduledChange scheduled = subscriptionRepository
                .findByCoachIdAndStatusIn(coach.getId(), List.of(Subscription.Status.SCHEDULED)).stream()
                .findFirst()
                .map(s -> new BillingStatusResponse.ScheduledChange(
                        s.getRazorpaySubscriptionId(), s.getPlanTier(), s.getCurrentPeriodStart()))
                .orElse(null);

        List<BillingStatusResponse.InvoiceSummary> invoices = invoiceRepository
                .findByCoachIdOrderByInvoiceDateDesc(coach.getId())
                .stream()
                .map(inv -> new BillingStatusResponse.InvoiceSummary(
                        inv.getId(), inv.getInvoiceNumber(),
                        inv.getAmountPaise(), inv.getGstAmountPaise(),
                        inv.getStatus(), inv.getInvoiceDate()))
                .toList();

        return new BillingStatusResponse(
                coach.getSubscriptionTier(), coach.getSubscriptionStatus(),
                coach.getTrialEndsAt(), subscriptionGate.hasAccess(coach), activeSub, scheduled, invoices);
    }

    private Coach requireCoach(UUID coachId) {
        return coachRepository.findById(coachId)
                .orElseThrow(() -> NutriCoachException.notFound("Coach not found"));
    }

    private Coach.SubscriptionTier toCoachTier(Subscription.PlanTier planTier) {
        return switch (planTier) {
            case STARTER      -> Coach.SubscriptionTier.STARTER;
            case PROFESSIONAL -> Coach.SubscriptionTier.PROFESSIONAL;
            case ENTERPRISE   -> Coach.SubscriptionTier.ENTERPRISE;
        };
    }
}
