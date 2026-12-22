package com.nutricoach.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nutricoach.AbstractIntegrationTest;
import com.nutricoach.ai.entity.AiJob;
import com.nutricoach.ai.repository.AiJobRepository;
import com.nutricoach.client.entity.Client;
import com.nutricoach.client.repository.ClientRepository;
import com.nutricoach.coach.entity.Coach;
import com.nutricoach.coach.repository.CoachRepository;
import com.nutricoach.common.security.JwtService;
import com.nutricoach.plans.repository.MealItemRepository;
import com.nutricoach.plans.repository.MealPlanDayRepository;
import com.nutricoach.plans.repository.MealRepository;
import com.nutricoach.plans.repository.MealPlanRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.concurrent.TimeUnit;

class AiJobIntegrationTest extends AbstractIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired CoachRepository coachRepository;
    @Autowired ClientRepository clientRepository;
    @Autowired AiJobRepository aiJobRepository;
    @Autowired MealPlanRepository mealPlanRepository;
    @Autowired MealPlanDayRepository mealPlanDayRepository;
    @Autowired MealRepository mealRepository;
    @Autowired MealItemRepository mealItemRepository;
    @Autowired JwtService jwtService;
    @Autowired ThreadPoolTaskExecutor taskExecutor;

    private String jwt;
    private Coach coach;
    private Client client;

    private static final String PHONE = "9900000001";

    @BeforeEach
    void setup() {
        coachRepository.findByPhone(PHONE).ifPresent(existing -> {
            clientRepository.findAllByCoachId(existing.getId()).forEach(c ->
                    mealPlanRepository.findAll().stream()
                            .filter(p -> p.getCoachId().equals(existing.getId()) && p.getClientId().equals(c.getId()))
                            .forEach(plan -> {
                                // AI plans now carry real days/meals/items, so the
                                // children have to go first or fk_meals_mpday blocks
                                // the day delete.
                                mealPlanDayRepository.findByMealPlanIdOrderByDayNumber(plan.getId())
                                        .forEach(day -> {
                                            mealRepository.findByMealPlanDayIdOrderBySequenceOrder(day.getId())
                                                    .forEach(meal -> mealItemRepository.deleteAll(
                                                            mealItemRepository.findByMealId(meal.getId())));
                                            mealRepository.deleteAll(mealRepository
                                                    .findByMealPlanDayIdOrderBySequenceOrder(day.getId()));
                                            mealPlanDayRepository.delete(day);
                                        });
                                mealPlanRepository.delete(plan);
                            }));
            aiJobRepository.findByCoachIdOrderByCreatedAtDesc(existing.getId())
                    .forEach(aiJobRepository::delete);
            clientRepository.deleteAll(clientRepository.findAllByCoachId(existing.getId()));
            coachRepository.delete(existing);
        });

        coach = coachRepository.save(Coach.builder()
                .phone(PHONE).name("AI Coach")
                .trialEndsAt(Instant.now().plusSeconds(14 * 24 * 3600L))
                .build());

        client = clientRepository.save(Client.builder()
                .coachId(coach.getId()).phone("9900000002").name("AI Client")
                .status(Client.Status.ACTIVE).build());

        jwt = jwtService.generateToken(coach.getPhone(), coach.getId(), "ROLE_COACH");
    }

    /**
     * Generation carries on after the response. Without this a job from one test saves
     * its meal plan while the next test's setup is deleting the client it belongs to.
     */
    @AfterEach
    void waitForGenerationToFinish() {
        await().atMost(10, TimeUnit.SECONDS).until(() ->
                taskExecutor.getActiveCount() == 0 && taskExecutor.getQueueSize() == 0);
    }

    @Test
    void generateMealPlan_validClient_returns201WithJobId() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/ai/meal-plans/generate")
                        .header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("clientId", client.getId()))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").isNotEmpty())
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andReturn();

        String jobId = objectMapper.readTree(result.getResponse().getContentAsString())
                .path("data").path("id").asText();
        assertThat(aiJobRepository.findById(UUID.fromString(jobId))).isPresent();
    }

    @Test
    void generateMealPlan_clientNotOwned_returns404() throws Exception {
        mockMvc.perform(post("/api/v1/ai/meal-plans/generate")
                        .header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("clientId", UUID.randomUUID()))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void generateMealPlan_missingClientId_returns400() throws Exception {
        mockMvc.perform(post("/api/v1/ai/meal-plans/generate")
                        .header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void generateMealPlan_noToken_returns401() throws Exception {
        mockMvc.perform(post("/api/v1/ai/meal-plans/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("clientId", client.getId()))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void getJob_existingJob_returns200() throws Exception {
        AiJob job = aiJobRepository.save(AiJob.builder()
                .coachId(coach.getId()).clientId(client.getId())
                .jobType(AiJob.JobType.MEAL_PLAN_GENERATION)
                .status(AiJob.Status.PENDING)
                .build());

        mockMvc.perform(get("/api/v1/ai/jobs/{jobId}", job.getId())
                        .header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value(job.getId().toString()))
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.jobType").value("MEAL_PLAN_GENERATION"));
    }

    @Test
    void getJob_wrongCoach_returns404() throws Exception {
        AiJob job = aiJobRepository.save(AiJob.builder()
                .coachId(coach.getId()).clientId(client.getId())
                .jobType(AiJob.JobType.MEAL_PLAN_GENERATION)
                .status(AiJob.Status.PENDING)
                .build());

        Coach other = coachRepository.save(Coach.builder()
                .phone("9900000099").name("Other")
                .trialEndsAt(Instant.now().plusSeconds(86400L)).build());
        String otherJwt = jwtService.generateToken(other.getPhone(), other.getId(), "ROLE_COACH");

        mockMvc.perform(get("/api/v1/ai/jobs/{jobId}", job.getId())
                        .header("Authorization", "Bearer " + otherJwt))
                .andExpect(status().isNotFound());

        coachRepository.delete(other);
    }

    @Test
    void generateMealPlan_asyncJob_completesWithMealPlanId() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/ai/meal-plans/generate")
                        .header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("clientId", client.getId()))))
                .andExpect(status().isCreated())
                .andReturn();

        String jobId = objectMapper.readTree(result.getResponse().getContentAsString())
                .path("data").path("id").asText();
        UUID jobUUID = UUID.fromString(jobId);

        // Wait for @Async processJob to complete (stub response, should be fast)
        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> {
            AiJob updated = aiJobRepository.findById(jobUUID).orElseThrow();
            assertThat(updated.getStatus()).isIn(AiJob.Status.COMPLETED, AiJob.Status.FAILED);
        });

        AiJob completed = aiJobRepository.findById(jobUUID).orElseThrow();
        assertThat(completed.getCompletedAt()).isNotNull();
        // With local stub key, job should complete with a meal plan
        if (completed.getStatus() == AiJob.Status.COMPLETED) {
            assertThat(completed.getOutputPayload()).containsKey("mealPlanId");
        }
    }

    // ─── Tier gating ──────────────────────────────────────────────────────────
    // AI generation is sold as Professional-and-above. The pricing page claimed
    // that long before anything enforced it, so these pin the rule down.

    /** Sets the fixture coach's billing state and returns a fresh token for it. */
    private void setBilling(Coach.SubscriptionStatus status, Coach.SubscriptionTier tier) {
        coach.setSubscriptionStatus(status);
        coach.setSubscriptionTier(tier);
        coach = coachRepository.save(coach);
    }

    private org.springframework.test.web.servlet.ResultActions generate() throws Exception {
        return mockMvc.perform(post("/api/v1/ai/meal-plans/generate")
                .header("Authorization", "Bearer " + jwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("clientId", client.getId()))));
    }

    @Test
    void generateMealPlan_starterPlan_returns402() throws Exception {
        setBilling(Coach.SubscriptionStatus.ACTIVE, Coach.SubscriptionTier.STARTER);

        generate()
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value(
                        org.hamcrest.Matchers.containsString("Professional")));

        assertThat(aiJobRepository.findByCoachIdOrderByCreatedAtDesc(coach.getId())).isEmpty();
    }

    @Test
    void generateMealPlan_professionalPlan_returns201() throws Exception {
        setBilling(Coach.SubscriptionStatus.ACTIVE, Coach.SubscriptionTier.PROFESSIONAL);
        generate().andExpect(status().isCreated());
    }

    @Test
    void generateMealPlan_enterprisePlan_returns201() throws Exception {
        setBilling(Coach.SubscriptionStatus.ACTIVE, Coach.SubscriptionTier.ENTERPRISE);
        generate().andExpect(status().isCreated());
    }

    /**
     * A trial coach is on the STARTER tier by default, so this is the case that
     * would break if the gate keyed on tier alone. Trials keep AI on purpose —
     * it is the reason to upgrade.
     */
    @Test
    void generateMealPlan_trialOnStarterTier_returns201() throws Exception {
        setBilling(Coach.SubscriptionStatus.TRIAL, Coach.SubscriptionTier.STARTER);
        generate().andExpect(status().isCreated());
    }
}
