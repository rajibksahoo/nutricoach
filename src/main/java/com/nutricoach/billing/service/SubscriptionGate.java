package com.nutricoach.billing.service;

import com.nutricoach.billing.entity.Subscription;
import com.nutricoach.billing.repository.SubscriptionRepository;
import com.nutricoach.client.repository.ClientRepository;
import com.nutricoach.coach.entity.Coach;
import com.nutricoach.coach.repository.CoachRepository;
import com.nutricoach.common.exception.NutriCoachException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

/**
 * Enforces per-tier client limits and per-tier feature access.
 *
 * Limits:
 *   TRIAL        →  5 active clients
 *   STARTER      → 25 active clients
 *   PROFESSIONAL → 100 active clients
 *   ENTERPRISE   → unlimited
 *
 * Features:
 *   AI meal-plan generation → TRIAL, PROFESSIONAL, ENTERPRISE (not STARTER)
 *
 * Lapsed coaches (trial over, payments failed, cancelled and past the paid period)
 * can read and edit what they have, but cannot add clients or use AI. Clients are
 * never cut off by their coach's billing.
 *
 * Both the caps and the feature rules are mirrored in the frontend's
 * {@code lib/plans.ts} catalogue, which is what the pricing page renders. Change
 * one and change the other, or the product sells something it does not deliver.
 */
@Service
@RequiredArgsConstructor
public class SubscriptionGate {

    private final CoachRepository coachRepository;
    private final ClientRepository clientRepository;
    private final SubscriptionRepository subscriptionRepository;

    @Transactional(readOnly = true)
    public void requireClientSlot(UUID coachId) {
        Coach coach = coachRepository.findById(coachId)
                .orElseThrow(() -> NutriCoachException.notFound("Coach not found"));

        requireAccess(coach);

        int limit = clientLimitFor(coach);
        if (limit == Integer.MAX_VALUE) return;

        long active = clientRepository.countByCoachIdAndDeletedAtIsNull(coachId);
        if (active >= limit) {
            String tierName = coach.getSubscriptionTier().name();
            throw NutriCoachException.paymentRequired(
                    "Client limit reached for " + tierName + " plan (" + limit + " clients). " +
                    "Please upgrade to add more clients.");
        }
    }

    /** How many more clients the plan has room for, or {@link Integer#MAX_VALUE} when unlimited. */
    @Transactional(readOnly = true)
    public int clientSlotsLeft(UUID coachId) {
        Coach coach = coachRepository.findById(coachId)
                .orElseThrow(() -> NutriCoachException.notFound("Coach not found"));
        requireAccess(coach);
        int limit = clientLimitFor(coach);
        if (limit == Integer.MAX_VALUE) return limit;
        return (int) Math.max(0, limit - clientRepository.countByCoachIdAndDeletedAtIsNull(coachId));
    }

    /**
     * Whether the coach is inside a trial or a period they have paid for.
     *
     * <p>A cancelled plan stays usable until its paid period ends, which is what
     * the refund policy and the cancel dialog both promise.
     */
    public boolean hasAccess(Coach coach) {
        Instant now = Instant.now();
        return switch (coach.getSubscriptionStatus()) {
            case TRIAL     -> coach.getTrialEndsAt() == null || coach.getTrialEndsAt().isAfter(now);
            case ACTIVE    -> true;
            case PAST_DUE  -> false;
            case CANCELLED -> subscriptionRepository.existsByCoachIdAndStatusAndCurrentPeriodEndAfter(
                    coach.getId(), Subscription.Status.CANCELLED, now);
        };
    }

    private void requireAccess(Coach coach) {
        if (hasAccess(coach)) return;
        throw NutriCoachException.paymentRequired(switch (coach.getSubscriptionStatus()) {
            case TRIAL    -> "Your free trial has ended. Choose a plan to add clients and use AI.";
            case PAST_DUE -> "Your last payment failed. Renew your plan to add clients and use AI.";
            default       -> "Your plan has ended. Choose a plan to add clients and use AI.";
        });
    }

    /** For AI that every plan includes: only a trial that ended or an unpaid plan stops it. */
    @Transactional(readOnly = true)
    public void requireAi(UUID coachId) {
        requireAccess(coachRepository.findById(coachId)
                .orElseThrow(() -> NutriCoachException.notFound("Coach not found")));
    }

    /**
     * AI meal-plan generation is a paid feature: it carries a real per-call cost
     * (OpenAI) and it is the reason to buy PROFESSIONAL over STARTER.
     *
     * <p>TRIAL keeps access on purpose — a coach who never sees the generator has
     * no reason to upgrade for it, and trial is already capped at 5 clients, so the
     * cost exposure is small.
     */
    @Transactional(readOnly = true)
    public void requireAiMealPlans(UUID coachId) {
        Coach coach = coachRepository.findById(coachId)
                .orElseThrow(() -> NutriCoachException.notFound("Coach not found"));

        requireAccess(coach);

        if (!hasAiMealPlans(coach)) {
            throw NutriCoachException.paymentRequired(
                    "AI meal plan generation is available on the Professional plan and above. "
                    + "Please upgrade to use it.");
        }
    }

    /**
     * Whether a coach's current tier/status includes AI meal-plan generation.
     * Public so read-only callers report the same answer this gate enforces.
     */
    public boolean hasAiMealPlans(Coach coach) {
        if (coach.getSubscriptionStatus() == Coach.SubscriptionStatus.TRIAL) {
            return true;
        }
        return switch (coach.getSubscriptionTier()) {
            case STARTER                   -> false;
            case PROFESSIONAL, ENTERPRISE  -> true;
        };
    }

    /**
     * Client cap for a coach's current tier/status. {@link Integer#MAX_VALUE} means unlimited.
     * Public so read-only callers (e.g. the dashboard) report the same limit this gate enforces.
     */
    public int clientLimitFor(Coach coach) {
        // During trial, use TRIAL limits regardless of tier
        if (coach.getSubscriptionStatus() == Coach.SubscriptionStatus.TRIAL) {
            return 5;
        }
        return switch (coach.getSubscriptionTier()) {
            case STARTER      -> 25;
            case PROFESSIONAL -> 100;
            case ENTERPRISE   -> Integer.MAX_VALUE;
        };
    }
}
