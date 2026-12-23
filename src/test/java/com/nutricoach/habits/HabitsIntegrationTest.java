package com.nutricoach.habits;

import com.jayway.jsonpath.JsonPath;
import com.nutricoach.AbstractIntegrationTest;
import com.nutricoach.client.entity.Client;
import com.nutricoach.client.repository.ClientRepository;
import com.nutricoach.coach.entity.Coach;
import com.nutricoach.coach.repository.CoachRepository;
import com.nutricoach.common.security.JwtService;
import com.nutricoach.notifications.scheduler.HabitReminderScheduler;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Habits and tasks from the coach's library to the client's log, and the evening reminder. */
class HabitsIntegrationTest extends AbstractIntegrationTest {

    private static final LocalDate TODAY = LocalDate.now();
    private static final String STEPS = """
            {"kind":"HABIT","name":"Steps","targetValue":8000,"unit":"steps","remind":true}""";
    private static final String STRETCH = "{\"kind\":\"HABIT\",\"name\":\"Stretch\",\"remind\":false}";

    @Autowired MockMvc mockMvc;
    @Autowired CoachRepository coachRepository;
    @Autowired ClientRepository clientRepository;
    @Autowired JwtService jwtService;
    @Autowired JdbcTemplate jdbc;
    @Autowired HabitReminderScheduler scheduler;

    private Coach coach;
    private Client asha, ravi;
    private String coachJwt, rivalJwt, ashaJwt, raviJwt;

    @BeforeEach
    void setup() {
        cleanup("9700080001");
        cleanup("9700080002");
        coach = coach("9700080001");
        Coach rival = coach("9700080002");
        coachJwt = jwtService.generateToken(coach.getPhone(), coach.getId(), "ROLE_COACH");
        rivalJwt = jwtService.generateToken(rival.getPhone(), rival.getId(), "ROLE_COACH");
        asha = client("9700080003", "Asha");
        ravi = client("9700080004", "Ravi");
        ashaJwt = jwtService.generateClientToken(asha.getPhone(), asha.getId(), coach.getId());
        raviJwt = jwtService.generateClientToken(ravi.getPhone(), ravi.getId(), coach.getId());
    }

    @Test
    void library_isCopiedToClients() throws Exception {
        String steps = id(post("/api/v1/tasks", coachJwt, STEPS));
        post("/api/v1/tasks/" + steps + "/assign", coachJwt, clients(asha, ravi)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data").value(2));
        put("/api/v1/tasks/" + steps, coachJwt, STEPS.replace("8000", "12000")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.targetValue").value(12000));
        delete("/api/v1/tasks/" + steps, coachJwt).andExpect(status().isOk());

        get("/api/v1/tasks", coachJwt).andExpect(jsonPath("$.data", hasSize(0)));
        get("/api/v1/clients/" + asha.getId() + "/tasks", coachJwt)
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].targetValue").value(8000));
    }

    @Test
    void libraryTask_getsItsDueDateWhenAssigned() throws Exception {
        String task = id(post("/api/v1/tasks", coachJwt, "{\"kind\":\"TASK\",\"name\":\"Buy a food scale\"}"));
        post("/api/v1/tasks/" + task + "/assign", coachJwt,
                clients(asha).replace("}", ",\"dueDate\":\"" + TODAY.plusDays(3) + "\"}")).andExpect(status().isCreated());
        get("/api/v1/portal/tasks", ashaJwt).andExpect(jsonPath("$.data[0].dueDate").value(TODAY.plusDays(3).toString()));
    }

    @Test
    void habitWithTarget_isDoneOnceReached() throws Exception {
        String steps = give(asha, STEPS);

        log(steps, TODAY, "\"value\":5000").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.logs[0].done").value(false));
        log(steps, TODAY, "\"value\":8000")
                .andExpect(jsonPath("$.data.logs", hasSize(1)))
                .andExpect(jsonPath("$.data.logs[0].value").value(8000))
                .andExpect(jsonPath("$.data.logs[0].done").value(true))
                .andExpect(jsonPath("$.data.streak").value(1));
        log(steps, TODAY.minusDays(1), "\"value\":9000").andExpect(jsonPath("$.data.streak").value(2));
        // Today still being open does not end the streak; missing yesterday does.
        log(steps, TODAY, "\"value\":null").andExpect(jsonPath("$.data.streak").value(1));
        log(steps, TODAY.minusDays(1), "\"value\":10").andExpect(jsonPath("$.data.streak").value(0));

        get("/api/v1/clients/" + asha.getId() + "/tasks", coachJwt).andExpect(jsonPath("$.data[0].logs", hasSize(2)));
    }

    @Test
    void habitWithoutTarget_isTickedOff_andATaskOnlyOnce() throws Exception {
        String stretch = give(asha, STRETCH);
        log(stretch, TODAY, "\"done\":true").andExpect(jsonPath("$.data.logs[0].done").value(true))
                .andExpect(jsonPath("$.data.done").value(false));

        String task = give(asha, "{\"kind\":\"TASK\",\"name\":\"Send photos\",\"dueDate\":\"" + TODAY + "\"}");
        log(task, TODAY.minusDays(1), "\"done\":true").andExpect(jsonPath("$.data.done").value(true));
        log(task, TODAY, "\"done\":false").andExpect(jsonPath("$.data.done").value(false));
    }

    @Test
    void log_rejectsDaysOutOfReachAndBadValues() throws Exception {
        String steps = give(asha, STEPS);
        log(steps, TODAY.minusDays(8), "\"value\":1").andExpect(status().isBadRequest());
        log(steps, TODAY.plusDays(2), "\"value\":1").andExpect(status().isBadRequest());
        log(steps, TODAY, "\"value\":-1").andExpect(status().isBadRequest());
        post("/api/v1/tasks", coachJwt, "{\"kind\":\"HABIT\",\"name\":\"\"}").andExpect(status().isBadRequest());
        post("/api/v1/tasks", coachJwt, STEPS.replace("8000", "0")).andExpect(status().isBadRequest());
        put("/api/v1/tasks/" + steps, coachJwt, "{\"kind\":\"TASK\",\"name\":\"Steps\"}").andExpect(status().isBadRequest());
    }

    @Test
    void habits_belongToOneCoachAndOneClient() throws Exception {
        String template = id(post("/api/v1/tasks", coachJwt, STEPS));
        String steps = give(asha, STEPS);

        get("/api/v1/tasks", rivalJwt).andExpect(jsonPath("$.data", hasSize(0)));
        put("/api/v1/tasks/" + steps, rivalJwt, STEPS).andExpect(status().isNotFound());
        delete("/api/v1/tasks/" + steps, rivalJwt).andExpect(status().isNotFound());
        post("/api/v1/tasks/" + template + "/assign", rivalJwt, clients(asha)).andExpect(status().isNotFound());
        String own = id(post("/api/v1/tasks", rivalJwt, STEPS));
        post("/api/v1/tasks/" + own + "/assign", rivalJwt, clients(asha)).andExpect(status().isNotFound());
        get("/api/v1/clients/" + asha.getId() + "/tasks", rivalJwt).andExpect(status().isNotFound());
        post("/api/v1/clients/" + asha.getId() + "/tasks", rivalJwt, STEPS).andExpect(status().isNotFound());
        // A habit that is already with a client is not a template.
        post("/api/v1/tasks/" + steps + "/assign", coachJwt, clients(ravi)).andExpect(status().isNotFound());

        put("/api/v1/portal/tasks/" + steps + "/log", raviJwt, "{\"date\":\"" + TODAY + "\",\"value\":1}")
                .andExpect(status().isNotFound());
        get("/api/v1/portal/tasks", raviJwt).andExpect(jsonPath("$.data", hasSize(0)));
        get("/api/v1/portal/tasks", null).andExpect(status().isUnauthorized());
        get("/api/v1/tasks", ashaJwt).andExpect(status().isForbidden());
    }

    @Test
    void reminder_goesOnceToClientsWithSomethingOpen() throws Exception {
        String ashaSteps = give(asha, STEPS);
        give(ravi, STRETCH); // reminders off
        give(ravi, "{\"kind\":\"TASK\",\"name\":\"Later\",\"remind\":true,\"dueDate\":\"" + TODAY.plusDays(1) + "\"}");

        log(ashaSteps, TODAY, "\"value\":8000");
        scheduler.sendHabitReminders();
        assertThat(reminders(asha)).isZero();

        log(ashaSteps, TODAY, "\"value\":100");
        scheduler.sendHabitReminders();
        scheduler.sendHabitReminders();
        assertThat(reminders(asha)).isEqualTo(1);
        assertThat(reminders(ravi)).isZero();

        // Due today now, but Ravi is no longer being coached.
        jdbc.update("UPDATE client_tasks SET due_date = ? WHERE client_id = ? AND kind = 'TASK'", TODAY, ravi.getId());
        jdbc.update("UPDATE clients SET status = 'INACTIVE' WHERE id = ?", ravi.getId());
        scheduler.sendHabitReminders();
        assertThat(reminders(ravi)).isZero();
        jdbc.update("UPDATE clients SET status = 'ACTIVE' WHERE id = ?", ravi.getId());
        scheduler.sendHabitReminders();
        assertThat(reminders(ravi)).isEqualTo(1);
    }

    private int reminders(Client client) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM notification_logs WHERE type = 'HABIT_REMINDER' AND client_id = ?",
                Integer.class, client.getId());
    }

    private String give(Client client, String body) throws Exception {
        return id(post("/api/v1/clients/" + client.getId() + "/tasks", coachJwt, body));
    }

    private ResultActions log(String task, LocalDate date, String what) throws Exception {
        return put("/api/v1/portal/tasks/" + task + "/log", ashaJwt, "{\"date\":\"" + date + "\"," + what + "}");
    }

    private static String clients(Client... clients) {
        return "{\"clientIds\":[" + String.join(",", java.util.Arrays.stream(clients)
                .map(c -> "\"" + c.getId() + "\"").toList()) + "]}";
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
