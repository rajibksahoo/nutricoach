package com.nutricoach.forms;

import com.jayway.jsonpath.JsonPath;
import com.nutricoach.AbstractIntegrationTest;
import com.nutricoach.client.entity.Client;
import com.nutricoach.client.repository.ClientRepository;
import com.nutricoach.coach.entity.Coach;
import com.nutricoach.coach.repository.CoachRepository;
import com.nutricoach.common.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Questionnaires sent to clients, and the coach's own questions in a check-in. */
class FormsIntegrationTest extends AbstractIntegrationTest {

    private static final String HEALTH = """
            {"name":"Health check","type":"QUESTIONNAIRE","automatic":%s,"questions":[
              {"id":"heart","type":"YES_NO","label":"Any heart condition?","required":true,"alertOnYes":true},
              {"id":"goal","type":"SINGLE_CHOICE","label":"Main goal","required":false,"options":["Lose fat","Get stronger"],"alertOnYes":true},
              {"id":"age","type":"NUMBER","label":"Age","required":false}]}""";
    private static final String WEEKLY = """
            {"name":"%s","type":"CHECK_IN","automatic":%s,"questions":[
              {"id":"energy","type":"SCALE","label":"%s","required":true},
              {"id":"pain","type":"YES_NO","label":"Any pain?","required":false,"alertOnYes":true}]}""";

    @Autowired MockMvc mockMvc;
    @Autowired CoachRepository coachRepository;
    @Autowired ClientRepository clientRepository;
    @Autowired JwtService jwtService;
    @Autowired JdbcTemplate jdbc;

    private Coach coach;
    private Client asha, ravi;
    private String coachJwt, rivalJwt, ashaJwt, raviJwt;

    @BeforeEach
    void setup() {
        cleanup("9700070001");
        cleanup("9700070002");
        coach = coach("9700070001");
        Coach rival = coach("9700070002");
        coachJwt = jwtService.generateToken(coach.getPhone(), coach.getId(), "ROLE_COACH");
        rivalJwt = jwtService.generateToken(rival.getPhone(), rival.getId(), "ROLE_COACH");
        asha = client("9700070003", "Asha");
        ravi = client("9700070004", "Ravi");
        ashaJwt = jwtService.generateClientToken(asha.getPhone(), asha.getId(), coach.getId());
        raviJwt = jwtService.generateClientToken(ravi.getPhone(), ravi.getId(), coach.getId());
    }

    // ── The coach's forms ─────────────────────────────────────────────────────

    @Test
    void form_isSavedChangedAndDeleted() throws Exception {
        String form = id(post("/api/v1/forms", coachJwt, HEALTH.formatted(false))
                .andExpect(jsonPath("$.data.questions", hasSize(3)))
                .andExpect(jsonPath("$.data.questions[0].alertOnYes").value(true))
                // Only a yes/no question can raise an alert.
                .andExpect(jsonPath("$.data.questions[1].alertOnYes").value(false)));

        put("/api/v1/forms/" + form, coachJwt, """
                {"name":" Renamed ","type":"QUESTIONNAIRE","questions":[{"type":"LONG_TEXT","label":"Anything else?"}]}""")
                .andExpect(status().isOk());
        get("/api/v1/forms/" + form, coachJwt)
                .andExpect(jsonPath("$.data.name").value("Renamed"))
                .andExpect(jsonPath("$.data.questions", hasSize(1)))
                .andExpect(jsonPath("$.data.questions[0].id").isNotEmpty());

        delete("/api/v1/forms/" + form, coachJwt).andExpect(status().isOk());
        get("/api/v1/forms", coachJwt).andExpect(jsonPath("$.data", hasSize(0)));
    }

    @Test
    void form_rejectsWhatClientsCouldNotFillIn() throws Exception {
        post("/api/v1/forms", coachJwt, "{\"name\":\"Empty\",\"type\":\"CHECK_IN\",\"questions\":[]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Add at least one question"));
        post("/api/v1/forms", coachJwt, "{\"name\":\"Blank\",\"type\":\"CHECK_IN\",\"questions\":[{\"type\":\"SCALE\",\"label\":\" \"}]}")
                .andExpect(status().isBadRequest());
        post("/api/v1/forms", coachJwt, "{\"name\":\"One\",\"type\":\"CHECK_IN\",\"questions\":[{\"type\":\"SINGLE_CHOICE\",\"label\":\"Pick\",\"options\":[\"A\",\"A\"]}]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Add at least two choices to: Pick"));

        String form = id(post("/api/v1/forms", coachJwt, HEALTH.formatted(false)));
        put("/api/v1/forms/" + form, coachJwt, WEEKLY.formatted("Weekly", false, "Energy")).andExpect(status().isBadRequest());
    }

    @Test
    void forms_belongToOneCoach() throws Exception {
        String form = id(post("/api/v1/forms", coachJwt, HEALTH.formatted(false)));
        String checkIn = id(post("/api/v1/forms", coachJwt, WEEKLY.formatted("Weekly", false, "Energy")));
        String sent = send(form, asha);

        get("/api/v1/forms", rivalJwt).andExpect(jsonPath("$.data", hasSize(0)));
        get("/api/v1/forms/" + form, rivalJwt).andExpect(status().isNotFound());
        put("/api/v1/forms/" + form, rivalJwt, HEALTH.formatted(false)).andExpect(status().isNotFound());
        delete("/api/v1/forms/" + form, rivalJwt).andExpect(status().isNotFound());
        post("/api/v1/forms/" + form + "/send", rivalJwt, clients(asha)).andExpect(status().isNotFound());
        String own = id(post("/api/v1/forms", rivalJwt, HEALTH.formatted(false)));
        post("/api/v1/forms/" + own + "/send", rivalJwt, clients(asha)).andExpect(status().isNotFound());

        get("/api/v1/clients/" + asha.getId() + "/forms", rivalJwt).andExpect(status().isNotFound());
        delete("/api/v1/clients/" + asha.getId() + "/forms/" + sent, rivalJwt).andExpect(status().isNotFound());
        put("/api/v1/clients/" + asha.getId() + "/check-in-form", rivalJwt, "{\"formId\":\"" + checkIn + "\"}")
                .andExpect(status().isNotFound());

        get("/api/v1/portal/forms/" + sent, raviJwt).andExpect(status().isNotFound());
        put("/api/v1/portal/forms/" + sent + "/answers", raviJwt, answer("heart", "No")).andExpect(status().isNotFound());

        get("/api/v1/forms", null).andExpect(status().isUnauthorized());
        get("/api/v1/portal/forms", null).andExpect(status().isUnauthorized());
        get("/api/v1/forms", ashaJwt).andExpect(status().isForbidden());
        get("/api/v1/portal/forms", coachJwt).andExpect(status().isForbidden());
    }

    // ── Questionnaires ────────────────────────────────────────────────────────

    @Test
    void questionnaire_goesToTheClientAndComesBackAnswered() throws Exception {
        String form = id(post("/api/v1/forms", coachJwt, HEALTH.formatted(false)));
        String sent = send(form, asha);
        // Editing the form afterwards does not change what Asha was asked.
        put("/api/v1/forms/" + form, coachJwt, """
                {"name":"Changed","type":"QUESTIONNAIRE","questions":[{"type":"LONG_TEXT","label":"Different"}]}""");

        get("/api/v1/portal/forms", ashaJwt)
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].name").value("Health check"))
                .andExpect(jsonPath("$.data[0].questions", hasSize(3)))
                .andExpect(jsonPath("$.data[0].submittedAt").doesNotExist());
        get("/api/v1/portal/forms", raviJwt).andExpect(jsonPath("$.data", hasSize(0)));

        String url = "/api/v1/portal/forms/" + sent + "/answers";
        put(url, ashaJwt, "{\"answers\":[]}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Please answer: Any heart condition?"));
        put(url, ashaJwt, answer("heart", "Maybe")).andExpect(status().isBadRequest());

        put(url, ashaJwt, answer("heart", "Yes")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.submittedAt").isNotEmpty());
        put(url, ashaJwt, answer("heart", "No")).andExpect(status().isConflict());

        get("/api/v1/clients/" + asha.getId() + "/forms", coachJwt)
                .andExpect(jsonPath("$.data.forms[0].answers[0].label").value("Any heart condition?"))
                .andExpect(jsonPath("$.data.forms[0].answers[0].values[0]").value("Yes"))
                .andExpect(jsonPath("$.data.forms[0].answers[0].alert").value(true))
                .andExpect(jsonPath("$.data.forms[0].answers[1].values", hasSize(0)));
        String line = "Filled in Health check · 1 answer to check";
        get("/api/v1/clients/" + asha.getId() + "/activity", coachJwt)
                .andExpect(jsonPath("$.data[?(@.type == 'FORM')].summary", contains(line)));
        get("/api/v1/coach/dashboard/overview", coachJwt)
                .andExpect(jsonPath("$.data.activity[?(@.type == 'FORM')].summary", contains(line)));
    }

    @Test
    void sending_skipsClientsStillWaiting_andCanBeTakenBack() throws Exception {
        String form = id(post("/api/v1/forms", coachJwt, HEALTH.formatted(false)));
        String first = send(form, asha);
        post("/api/v1/forms/" + form + "/send", coachJwt, clients(asha, ravi)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.sent").value(1))
                .andExpect(jsonPath("$.data.alreadyWaiting").value(1));

        delete("/api/v1/clients/" + asha.getId() + "/forms/" + first, coachJwt).andExpect(status().isOk());
        get("/api/v1/portal/forms", ashaJwt).andExpect(jsonPath("$.data", hasSize(0)));
        send(form, asha);
        get("/api/v1/portal/forms", ashaJwt).andExpect(jsonPath("$.data", hasSize(1)));

        post("/api/v1/forms/" + form + "/send", coachJwt, "{\"clientIds\":[]}").andExpect(status().isBadRequest());
        String checkIn = id(post("/api/v1/forms", coachJwt, WEEKLY.formatted("Weekly", false, "Energy")));
        post("/api/v1/forms/" + checkIn + "/send", coachJwt, clients(asha)).andExpect(status().isNotFound());
    }

    @Test
    void automaticQuestionnaire_isWaitingForEveryNewClient() throws Exception {
        id(post("/api/v1/forms", coachJwt, HEALTH.formatted(true)));
        String newcomer = id(post("/api/v1/clients", coachJwt, "{\"name\":\"Meera\",\"phone\":\"9700070005\"}"));

        get("/api/v1/clients/" + newcomer + "/forms", coachJwt)
                .andExpect(jsonPath("$.data.forms", hasSize(1)))
                .andExpect(jsonPath("$.data.forms[0].name").value("Health check"));
        get("/api/v1/portal/forms", ashaJwt).andExpect(jsonPath("$.data", hasSize(0)));
    }

    // ── Check-in questions ────────────────────────────────────────────────────

    @Test
    void checkIn_asksTheCoachsQuestions() throws Exception {
        String usual = id(post("/api/v1/forms", coachJwt, WEEKLY.formatted("Usual", true, "Energy")));
        get("/api/v1/portal/check-ins/questions", ashaJwt).andExpect(jsonPath("$.data.questions[0].label").value("Energy"));

        checkIn(ashaJwt, 0, "").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Please answer: Energy"));
        checkIn(ashaJwt, 0, answers("energy", "11")).andExpect(status().isBadRequest());
        checkIn(ashaJwt, 0, """
                ,"coachNotes":"sneaky","answers":[{"questionId":"energy","values":["7"]},{"questionId":"pain","values":["Yes"]}]""")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.coachNotes").doesNotExist());

        get("/api/v1/clients/" + asha.getId() + "/check-ins", coachJwt)
                .andExpect(jsonPath("$.data[0].answers[0].values[0]").value("7"))
                .andExpect(jsonPath("$.data[0].answers[1].alert").value(true));
        get("/api/v1/clients/" + asha.getId() + "/activity", coachJwt).andExpect(jsonPath(
                "$.data[?(@.type == 'CHECK_IN')].summary", contains("Checked in — 80% adherence · 1 answer to check")));

        // A coach can still record a check-in without answering their own questions.
        post("/api/v1/clients/" + ravi.getId() + "/check-ins", coachJwt, "{\"checkInDate\":\"" + LocalDate.now() + "\"}")
                .andExpect(status().isCreated());

        delete("/api/v1/forms/" + usual, coachJwt).andExpect(status().isOk());
        get("/api/v1/portal/check-ins/questions", ashaJwt).andExpect(jsonPath("$.data.questions", hasSize(0)));
        checkIn(ashaJwt, 1, "").andExpect(status().isCreated()).andExpect(jsonPath("$.data.answers").doesNotExist());
    }

    @Test
    void checkInForm_canDifferForOneClient_andOnlyOneIsUsual() throws Exception {
        String first = id(post("/api/v1/forms", coachJwt, WEEKLY.formatted("First", true, "First energy")));
        String second = id(post("/api/v1/forms", coachJwt, WEEKLY.formatted("Second", true, "Second energy")));
        get("/api/v1/forms/" + first, coachJwt).andExpect(jsonPath("$.data.automatic").value(false));
        put("/api/v1/forms/" + first, coachJwt, WEEKLY.formatted("First", true, "First energy")).andExpect(status().isOk());
        get("/api/v1/forms/" + second, coachJwt).andExpect(jsonPath("$.data.automatic").value(false));

        String url = "/api/v1/clients/" + asha.getId();
        put(url + "/check-in-form", coachJwt, "{\"formId\":\"" + second + "\"}").andExpect(status().isOk());
        get(url + "/forms", coachJwt).andExpect(jsonPath("$.data.checkInFormId").value(second));
        assertQuestion(ashaJwt, "Second energy");
        assertQuestion(raviJwt, "First energy");

        // A deleted form falls back to the usual one, and so does clearing the choice.
        delete("/api/v1/forms/" + second, coachJwt);
        assertQuestion(ashaJwt, "First energy");
        get(url + "/forms", coachJwt).andExpect(jsonPath("$.data.checkInFormId").doesNotExist());
        put(url + "/check-in-form", coachJwt, "{\"formId\":null}").andExpect(status().isOk());

        String questionnaire = id(post("/api/v1/forms", coachJwt, HEALTH.formatted(false)));
        put(url + "/check-in-form", coachJwt, "{\"formId\":\"" + questionnaire + "\"}").andExpect(status().isNotFound());
    }

    private void assertQuestion(String jwt, String label) throws Exception {
        get("/api/v1/portal/check-ins/questions", jwt).andExpect(jsonPath("$.data.questions[0].label").value(label));
    }

    private ResultActions checkIn(String jwt, int daysAgo, String more) throws Exception {
        return post("/api/v1/portal/check-ins", jwt, "{\"checkInDate\":\"" + LocalDate.now().minusDays(daysAgo)
                + "\",\"adherencePercent\":80" + more + "}");
    }

    private static String answers(String question, String value) {
        return ",\"answers\":[{\"questionId\":\"" + question + "\",\"values\":[\"" + value + "\"]}]";
    }

    private static String answer(String question, String value) {
        return "{" + answers(question, value).substring(1) + "}";
    }

    private static String clients(Client... clients) {
        return "{\"clientIds\":[" + String.join(",", java.util.Arrays.stream(clients)
                .map(c -> "\"" + c.getId() + "\"").toList()) + "]}";
    }

    /** Sends a form and returns the id of the client's copy. */
    private String send(String form, Client client) throws Exception {
        post("/api/v1/forms/" + form + "/send", coachJwt, clients(client)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.sent").value(1));
        return jdbc.queryForObject("SELECT id FROM client_forms WHERE client_id = ? AND deleted_at IS NULL AND submitted_at IS NULL",
                UUID.class, client.getId()).toString();
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private ResultActions call(HttpMethod method, String url, String jwt, String body) throws Exception {
        var req = request(method, url);
        if (jwt != null) req.header("Authorization", "Bearer " + jwt);
        if (body != null) req.contentType(MediaType.APPLICATION_JSON).content(body);
        return mockMvc.perform(req);
    }

    private ResultActions get(String url, String jwt) throws Exception { return call(HttpMethod.GET, url, jwt, null); }
    private ResultActions post(String url, String jwt, String body) throws Exception { return call(HttpMethod.POST, url, jwt, body); }
    private ResultActions put(String url, String jwt, String body) throws Exception { return call(HttpMethod.PUT, url, jwt, body); }
    private ResultActions delete(String url, String jwt) throws Exception { return call(HttpMethod.DELETE, url, jwt, null); }

    private static String id(ResultActions result) throws Exception {
        return JsonPath.read(result.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.data.id");
    }

    private Coach coach(String phone) {
        return coachRepository.save(Coach.builder().phone(phone).name("Coach " + phone)
                .trialEndsAt(Instant.now().plusSeconds(86400)).build());
    }

    private Client client(String phone, String name) {
        return clientRepository.save(Client.builder().coachId(coach.getId()).phone(phone).name(name)
                .status(Client.Status.ACTIVE).build());
    }

    private void cleanup(String phone) {
        coachRepository.findByPhone(phone).ifPresent(c -> {
            jdbc.update("UPDATE clients SET check_in_form_id = NULL WHERE coach_id = ?", c.getId());
            for (String table : List.of("notification_logs", "client_task_logs", "client_tasks", "client_forms", "forms",
                    "check_ins", "progress_photos", "progress_logs", "clients")) {
                jdbc.update("DELETE FROM " + table + " WHERE coach_id = ?", c.getId());
            }
            coachRepository.delete(c);
        });
    }
}
