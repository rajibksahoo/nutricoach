package com.nutricoach.ai;

import com.jayway.jsonpath.JsonPath;
import com.nutricoach.AbstractIntegrationTest;
import com.nutricoach.ai.service.OpenAiClient;
import com.nutricoach.client.entity.Client;
import com.nutricoach.client.repository.ClientRepository;
import com.nutricoach.coach.entity.Coach;
import com.nutricoach.coach.repository.CoachRepository;
import com.nutricoach.common.security.JwtService;
import com.nutricoach.foodlog.service.OpenFoodFactsClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Programs written from a coach's text, and suggested replies to check-ins. */
class AiCoachToolsIntegrationTest extends AbstractIntegrationTest {

    private static final String PROGRAMS = "/api/v1/ai/programs";
    private static final String TEXT = "{\"text\":\"Four weeks of strength for a beginner, two days a week\"}";
    private static final LocalDate TODAY = LocalDate.now();

    @Autowired MockMvc mockMvc;
    @Autowired CoachRepository coachRepository;
    @Autowired ClientRepository clientRepository;
    @Autowired JwtService jwtService;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper mapper;
    @MockitoSpyBean OpenAiClient openAi;
    /** Not used here. With the same two as FoodLogIntegrationTest, both share one running app. */
    @MockitoBean OpenFoodFactsClient openFoodFacts;

    private Coach coach;
    private Client asha;
    private String jwt, rivalJwt, ashaJwt;

    @BeforeEach
    void setup() {
        cleanup("9700098001");
        cleanup("9700098002");
        coach = coach("9700098001");
        Coach rival = coach("9700098002");
        jwt = jwtService.generateToken(coach.getPhone(), coach.getId(), "ROLE_COACH");
        rivalJwt = jwtService.generateToken(rival.getPhone(), rival.getId(), "ROLE_COACH");
        asha = clientRepository.save(Client.builder().coachId(coach.getId()).phone("9700098003").name("Asha Rao")
                .status(Client.Status.ACTIVE).build());
        ashaJwt = jwtService.generateClientToken(asha.getPhone(), asha.getId(), coach.getId());
    }

    // ── A program: from text to a draft ───────────────────────────────────────

    @Test
    void draft_hasTheWholeProgram_andFlagsWhatWeDoNotHave() throws Exception {
        String json = draft();
        assertThat((String) JsonPath.read(json, "$.data.draft.name")).isEqualTo("4-week strength start");
        assertThat((List<?>) JsonPath.read(json, "$.data.draft.days")).hasSize(8);
        assertThat((Integer) JsonPath.read(json, "$.data.draft.days[7].dayNumber")).isEqualTo(25); // week 4, Thursday
        assertThat((Map<String, ?>) JsonPath.read(json, "$.data")).doesNotContainKey("programId");

        List<Map<String, Object>> main = JsonPath.read(json, "$.data.draft.workouts[0].sections[1].exercises");
        assertThat(main.get(0)).containsEntry("name", "Back squat").containsEntry("weight", "40kg").containsEntry("increaseKg", 2.5);
        assertThat(main.get(0).get("exerciseId")).isNotNull();
        assertThat(main.get(1)).containsEntry("name", "Landmine twist").doesNotContainKey("exerciseId");
        assertThat((List<?>) main.get(1).get("suggestions")).isNotEmpty();
        assertThat(count("programs")).isZero();
        assertThat(count("workouts")).isZero();
    }

    @Test
    void draft_isCutToWhatWeCanSave() throws Exception {
        answer("""
                {"name": "", "description": null, "weeks": 40, "modality": "Zumba", "experienceLevel": "Beginner",
                 "workouts": [
                   {"name": "Empty", "sections": []},
                   {"name": "Legs", "sections": [{"name": "Main", "type": "NOPE", "format": "STRAIGHT", "rounds": 4, "minutes": null,
                     "exercises": [{"name": "Front squats", "sets": 900, "reps": 5, "seconds": -1, "restSeconds": 0, "weight": "60kg",
                       "percentOfMax": 80, "increaseKg": 2.5, "tempo": null, "rpe": 14, "notes": null}]}]},
                   {"name": "Arms", "sections": [{"name": "Main", "type": "MAIN", "format": "AMRAP", "rounds": null, "minutes": 7.5,
                     "exercises": [{"name": "Barbell curl", "sets": 3, "reps": 5, "seconds": null, "restSeconds": null, "weight": null,
                       "percentOfMax": null, "increaseKg": null, "tempo": null, "rpe": null, "notes": null}]}]}],
                 "schedule": [{"weeks": [1, 13], "weekday": 1, "workout": 1}, {"weeks": [1], "weekday": 1, "workout": 2},
                              {"weeks": [2], "weekday": 9, "workout": 1}, {"weeks": [2], "weekday": 2, "workout": 0}],
                 "notes": []}""");
        String json = draft();
        Map<String, Object> draft = JsonPath.read(json, "$.data.draft");
        assertThat(draft).containsEntry("name", "New program").containsEntry("weeks", 12).doesNotContainKey("modality");
        // The empty workout is gone, and the others keep their days.
        assertThat((List<?>) draft.get("days")).isEqualTo(List.of(Map.of("dayNumber", 1, "workout", 0)));
        assertThat((String) JsonPath.read(json, "$.data.draft.notes[0]")).contains("Week 1 Monday had two workouts").contains("Legs");
        assertThat((String) JsonPath.read(json, "$.data.draft.workouts[0].sections[0].type")).isEqualTo("MAIN");
        assertThat((Map<String, ?>) JsonPath.read(json, "$.data.draft.workouts[0].sections[0]")).doesNotContainKey("rounds");
        assertThat((Integer) JsonPath.read(json, "$.data.draft.workouts[1].sections[0].durationSeconds")).isEqualTo(450);
        Map<String, Object> squat = JsonPath.read(json, "$.data.draft.workouts[0].sections[0].exercises[0]");
        assertThat(squat).containsEntry("name", "Front squat").containsEntry("percentOfMax", 80);
        assertThat(squat).doesNotContainKeys("sets", "durationSeconds", "restSeconds", "weight", "increaseKg", "rpe");
        // Whatever we made of it can be saved.
        save(json, mapper.writeValueAsString(draft)).andExpect(status().isCreated());
    }

    @Test
    void draft_thatFails_saysWhy_andDoesNotCountTowardsTheLimit() throws Exception {
        answer("{\"name\":\"x\",\"weeks\":1,\"workouts\":[],\"schedule\":[],\"notes\":[]}");
        assertThat(draftError()).startsWith("We found no workouts in this");
        doThrow(new OpenAiClient.AnswerTooLongException()).when(openAi).json(any(), any(), any(), anyInt(), any());
        assertThat(draftError()).startsWith("This plan is too long");
        doThrow(new RuntimeException("secret detail")).when(openAi).json(any(), any(), any(), anyInt(), any());
        assertThat(draftError()).startsWith("We couldn't turn this into a program");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM ai_jobs WHERE coach_id = ? AND status <> 'FAILED'", Integer.class, coach.getId())).isZero();
    }

    @Test
    void onlyTheTextAndBuiltInNames_areSent_andTheTextIsNotKept() throws Exception {
        jdbc.update("INSERT INTO exercises (id, coach_id, name, category, is_custom) VALUES (gen_random_uuid(), ?, 'Asha special', 'strength', true)", coach.getId());
        answer("{}");
        draftError();
        ArgumentCaptor<String> sent = ArgumentCaptor.forClass(String.class);
        verify(openAi).json(any(), sent.capture(), any(), anyInt(), any());
        assertThat(sent.getValue()).contains("Four weeks of strength", "Back squat").doesNotContain("Asha special", coach.getPhone(), coach.getName());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM ai_jobs WHERE coach_id = ? AND (input_payload::text LIKE '%Four weeks%' "
                + "OR output_payload::text LIKE '%Four weeks%')", Integer.class, coach.getId())).isZero();
    }

    @Test
    void aJobLostInARestart_isReportedAsFailed() throws Exception {
        String job = JsonPath.read(draft(), "$.data.jobId");
        jdbc.update("UPDATE ai_jobs SET status = 'PROCESSING', started_at = now() - interval '7 minutes' WHERE id = ?::uuid", job);
        call(HttpMethod.GET, PROGRAMS + "/" + job, jwt, null).andExpect(jsonPath("$.data.status").value("FAILED"))
                .andExpect(jsonPath("$.data.error").isNotEmpty());
    }

    // ── A program: saving it ──────────────────────────────────────────────────

    @Test
    void save_buildsEverything_once() throws Exception {
        String json = draft();
        String corrected = corrected(json);
        String program = JsonPath.read(save(json, corrected).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.data.programId");

        call(HttpMethod.GET, "/api/v1/library/programs/" + program, jwt, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.weeks").value(4)).andExpect(jsonPath("$.data.modality").value("Strength & Hypertrophy"))
                .andExpect(jsonPath("$.data.days", hasSize(8)));
        assertThat(count("workouts")).isEqualTo(2);
        assertThat(count("workout_sections")).isEqualTo(4);
        Map<String, Object> line = jdbc.queryForMap("""
                SELECT l.sets, l.reps, l.rest_seconds, l.weight, l.increase_kg FROM workout_section_exercises l
                JOIN workout_sections s ON s.id = l.section_id JOIN exercises e ON e.id = l.exercise_id
                WHERE s.coach_id = ? AND e.name = 'Back squat'""", coach.getId());
        assertThat(line).containsEntry("sets", 3).containsEntry("reps", 5).containsEntry("rest_seconds", 120).containsEntry("weight", "40kg");
        assertThat(jdbc.queryForList("SELECT name FROM exercises WHERE coach_id = ? AND is_custom", String.class, coach.getId()))
                .containsExactly("Landmine twist");

        // Pressing the button twice gives the same program.
        save(json, corrected).andExpect(status().isCreated()).andExpect(jsonPath("$.data.programId").value(program));
        assertThat(count("programs")).isEqualTo(1);
    }

    @Test
    void save_addsANewExerciseOnce_andUsesTheOneThatExists() throws Exception {
        String json = draft();
        String twice = corrected(json).replaceAll("\"exerciseId\":\"[^\"]+\",\"name\":\"Side plank\",\"addAsNew\":false",
                "\"name\":\"landmine TWIST\",\"addAsNew\":true");
        assertThat(twice).contains("landmine TWIST");
        save(json, twice).andExpect(status().isCreated());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM exercises WHERE coach_id = ?", Integer.class, coach.getId())).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM workout_section_exercises l JOIN exercises e ON e.id = l.exercise_id "
                + "WHERE e.coach_id = ?", Integer.class, coach.getId())).isEqualTo(2);
    }

    @Test
    void save_refusesWhatDoesNotFit_andKeepsNothing() throws Exception {
        String json = draft(), good = corrected(json);
        UUID theirs = UUID.randomUUID();
        jdbc.update("INSERT INTO exercises (id, coach_id, name, category, is_custom) SELECT ?, id, 'Theirs', 'strength', true FROM coaches WHERE phone = '9700098002'", theirs);

        save(json, good.replace("\"addAsNew\":true", "\"addAsNew\":false")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Choose an exercise for Landmine twist"));
        save(json, good.replaceFirst("\"exerciseId\":\"[^\"]+\"", "\"exerciseId\":\"" + theirs + "\"")).andExpect(status().isNotFound());
        save(json, good.replace("\"dayNumber\":25", "\"dayNumber\":29")).andExpect(status().isBadRequest()); // after week 4
        save(json, good.replace("\"dayNumber\":25", "\"dayNumber\":1")).andExpect(status().isBadRequest());  // twice on a day
        save(json, good.replace("\"workout\":1", "\"workout\":2")).andExpect(status().isBadRequest());
        save(json, good.replace("\"weeks\":4", "\"weeks\":13")).andExpect(status().isBadRequest());
        save(json, good.replace("\"sets\":3", "\"sets\":51")).andExpect(status().isBadRequest());
        save(json, good.replace("\"percentOfMax\":75", "\"percentOfMax\":75,\"increaseKg\":5")).andExpect(status().isBadRequest());
        for (String table : List.of("programs", "workouts", "workout_sections", "exercises")) assertThat(count(table)).as(table).isZero();
        save(json, good).andExpect(status().isCreated());
    }

    // ── A program: who may ────────────────────────────────────────────────────

    @Test
    void programs_areOnlyForTheCoachWhoAsked() throws Exception {
        String json = draft(), job = JsonPath.read(json, "$.data.jobId");
        call(HttpMethod.POST, PROGRAMS, null, TEXT).andExpect(status().isUnauthorized());
        call(HttpMethod.POST, PROGRAMS, ashaJwt, TEXT).andExpect(status().isForbidden());
        call(HttpMethod.POST, PROGRAMS, jwt, "{\"text\":\"short\"}").andExpect(status().isBadRequest());
        call(HttpMethod.POST, PROGRAMS, jwt, "{\"text\":\"" + "a".repeat(15_001) + "\"}").andExpect(status().isBadRequest());
        call(HttpMethod.GET, PROGRAMS + "/" + job, rivalJwt, null).andExpect(status().isNotFound());
        call(HttpMethod.POST, PROGRAMS + "/" + job + "/program", rivalJwt, corrected(json)).andExpect(status().isNotFound());
        jdbc.update("UPDATE ai_jobs SET status = 'PROCESSING' WHERE id = ?::uuid", job);
        save(json, corrected(json)).andExpect(status().isConflict());
    }

    @Test
    void everyPlanMayUseIt_untilTheTrialEndsOrTheDaysLimit() throws Exception {
        jdbc.update("UPDATE coaches SET subscription_status = 'ACTIVE', subscription_tier = 'STARTER' WHERE id = ?", coach.getId());
        call(HttpMethod.POST, PROGRAMS, jwt, TEXT).andExpect(status().isCreated());
        for (int i = 0; i < 9; i++) job("PROGRAM_DRAFT", null);
        call(HttpMethod.POST, PROGRAMS, jwt, TEXT).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.message").value(startsWith("You have used all 10 AI programs")));
        jdbc.update("UPDATE coaches SET subscription_status = 'PAST_DUE' WHERE id = ?", coach.getId());
        call(HttpMethod.POST, PROGRAMS, jwt, TEXT).andExpect(status().isPaymentRequired());
    }

    // ── A reply to a check-in ─────────────────────────────────────────────────

    @Test
    void suggestion_usesTheNameWeDidNotSend_andStoresNothing() throws Exception {
        String id = checkIn("My knee hurts when I squat");
        call(HttpMethod.POST, "/api/v1/portal/progress", ashaJwt, "{\"loggedDate\":\"" + TODAY + "\",\"weightKg\":71.5}").andExpect(status().isCreated());
        answer("""
                {"points": [{"text": "Knee pain when squatting", "alert": true}, {"text": " ", "alert": false}],
                 "reply": "Hi {name}, tell me more about your knee."}""");
        suggest(id, jwt).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.points", hasSize(1))).andExpect(jsonPath("$.data.points[0].alert").value(true))
                .andExpect(jsonPath("$.data.reply").value("Hi Asha, tell me more about your knee."));

        ArgumentCaptor<String> sent = ArgumentCaptor.forClass(String.class);
        verify(openAi).json(any(), sent.capture(), any(), anyInt(), any());
        assertThat(sent.getValue()).contains("Plan followed: 80%", "My knee hurts when I squat", "Weight: 71.5 kg")
                .doesNotContain("Asha", "Rao", asha.getPhone());
        assertThat(jdbc.queryForMap("SELECT job_type, status, output_payload, input_payload FROM ai_jobs WHERE coach_id = ?", coach.getId()))
                .containsEntry("job_type", "CHECK_IN_REPLY").containsEntry("status", "COMPLETED")
                .containsEntry("output_payload", null).containsEntry("input_payload", null);
        // Nothing was sent to the client.
        call(HttpMethod.GET, "/api/v1/check-ins/" + id + "/review", jwt, null).andExpect(jsonPath("$.data.checkIn.id").value(id))
                .andExpect(jsonPath("$.data.checkIn.reviewedAt").doesNotExist()).andExpect(jsonPath("$.data.checkIn.coachNotes").doesNotExist());
    }

    @Test
    void suggestion_thatFails_saysSo_andDoesNotCount() throws Exception {
        String id = checkIn("ok");
        answer("{\"points\":[],\"reply\":\"\"}");
        suggest(id, jwt).andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.errorCode").value("AI_UNAVAILABLE"));
        assertThat(jdbc.queryForObject("SELECT status FROM ai_jobs WHERE coach_id = ?", String.class, coach.getId())).isEqualTo("FAILED");
    }

    @Test
    void suggestion_isOnlyForTheClientsCoach_whileTheyHaveAccess() throws Exception {
        String id = checkIn("ok");
        suggest(id, null).andExpect(status().isUnauthorized());
        suggest(id, ashaJwt).andExpect(status().isForbidden());
        suggest(id, rivalJwt).andExpect(status().isNotFound());
        suggest(id, jwt).andExpect(status().isOk()).andExpect(jsonPath("$.data.reply").value(startsWith("Hi Asha")));
        for (int i = 0; i < 49; i++) job("CHECK_IN_REPLY", asha.getId());
        suggest(id, jwt).andExpect(status().isTooManyRequests());
        jdbc.update("UPDATE coaches SET trial_ends_at = now() - interval '1 day' WHERE id = ?", coach.getId());
        suggest(id, jwt).andExpect(status().isPaymentRequired());
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private void answer(String json) {
        doReturn(false).when(openAi).isStub();
        doReturn(json).when(openAi).json(any(), any(), any(), anyInt(), any());
    }

    /** Starts one and waits for it. */
    private String finished() throws Exception {
        String job = JsonPath.read(call(HttpMethod.POST, PROGRAMS, jwt, TEXT).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.data.jobId");
        for (int i = 0; i < 100; i++) {
            String json = call(HttpMethod.GET, PROGRAMS + "/" + job, jwt, null).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            if (!"PROCESSING".equals(JsonPath.read(json, "$.data.status"))) return json;
            Thread.sleep(100);
        }
        throw new AssertionError("The draft was not ready in 10 seconds");
    }

    private String draft() throws Exception {
        String json = finished();
        assertThat((String) JsonPath.read(json, "$.data.status")).as(json).isEqualTo("COMPLETED");
        return json;
    }

    private String draftError() throws Exception {
        String json = finished();
        assertThat((String) JsonPath.read(json, "$.data.status")).isEqualTo("FAILED");
        return JsonPath.read(json, "$.data.error");
    }

    /** The draft with the exercise we don't have marked as new. */
    private String corrected(String json) {
        return mapper.writeValueAsString(JsonPath.<Object>read(json, "$.data.draft"))
                .replace("\"name\":\"Landmine twist\",\"addAsNew\":false", "\"name\":\"Landmine twist\",\"addAsNew\":true");
    }

    private ResultActions save(String json, String body) throws Exception {
        return call(HttpMethod.POST, PROGRAMS + "/" + JsonPath.read(json, "$.data.jobId") + "/program", jwt, body);
    }

    private String checkIn(String note) throws Exception {
        return JsonPath.read(call(HttpMethod.POST, "/api/v1/portal/check-ins", ashaJwt, "{\"checkInDate\":\"" + TODAY
                + "\",\"adherencePercent\":80,\"clientNotes\":\"" + note + "\"}").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.data.id");
    }

    private ResultActions suggest(String id, String jwt) throws Exception {
        return call(HttpMethod.POST, "/api/v1/check-ins/" + id + "/reply-suggestion", jwt, null);
    }

    private void job(String type, UUID clientId) {
        jdbc.update("INSERT INTO ai_jobs (id, coach_id, client_id, job_type, status) VALUES (gen_random_uuid(), ?, ?, ?, 'COMPLETED')",
                coach.getId(), clientId, type);
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table + " WHERE coach_id = ?", Integer.class, coach.getId());
    }

    private ResultActions call(HttpMethod method, String url, String jwt, String body) throws Exception {
        var req = request(method, url);
        if (jwt != null) req.header("Authorization", "Bearer " + jwt);
        if (body != null) req.contentType(MediaType.APPLICATION_JSON).content(body);
        return mockMvc.perform(req);
    }

    private Coach coach(String phone) {
        return coachRepository.save(Coach.builder().phone(phone).name("Coach " + phone)
                .trialEndsAt(Instant.now().plusSeconds(86400)).build());
    }

    private void cleanup(String phone) {
        coachRepository.findByPhone(phone).ifPresent(c -> {
            for (String sql : new String[]{
                    "DELETE FROM program_days WHERE program_id IN (SELECT id FROM programs WHERE coach_id = ?)",
                    "DELETE FROM workout_section_exercises WHERE section_id IN (SELECT id FROM workout_sections WHERE coach_id = ?)",
                    "DELETE FROM workout_section_assignments WHERE workout_id IN (SELECT id FROM workouts WHERE coach_id = ?)"}) jdbc.update(sql, c.getId());
            for (String table : List.of("ai_jobs", "programs", "workouts", "workout_sections", "exercises", "check_ins",
                    "progress_logs", "notification_logs", "clients")) {
                jdbc.update("DELETE FROM " + table + " WHERE coach_id = ?", c.getId());
            }
            coachRepository.delete(c);
        });
    }
}
