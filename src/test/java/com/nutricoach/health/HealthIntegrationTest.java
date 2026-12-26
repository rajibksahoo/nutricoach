package com.nutricoach.health;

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

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Steps and sleep from the phone, and the habits they fill in. */
class HealthIntegrationTest extends AbstractIntegrationTest {

    private static final String MINE = "/api/v1/portal/health";
    private static final LocalDate TODAY = LocalDate.now();

    @Autowired MockMvc mockMvc;
    @Autowired CoachRepository coachRepository;
    @Autowired ClientRepository clientRepository;
    @Autowired JwtService jwtService;
    @Autowired JdbcTemplate jdbc;

    private Coach coach;
    private Client asha, ravi;
    private String coachJwt, rivalJwt, ashaJwt;

    @BeforeEach
    void setup() {
        cleanup("9700099001");
        cleanup("9700099002");
        coach = coach("9700099001");
        Coach rival = coach("9700099002");
        coachJwt = jwtService.generateToken(coach.getPhone(), coach.getId(), "ROLE_COACH");
        rivalJwt = jwtService.generateToken(rival.getPhone(), rival.getId(), "ROLE_COACH");
        asha = client("9700099003", "Asha Rao");
        ravi = client("9700099004", "Ravi");
        ashaJwt = jwtService.generateClientToken(asha.getPhone(), asha.getId(), coach.getId());
    }

    @Test
    void sendingAgain_updatesTheDay_andKeepsWhatIsLeftOut() throws Exception {
        send("{\"date\":\"%s\",\"steps\":4000,\"sleepMinutes\":430}", TODAY).andExpect(status().isOk());
        send("{\"date\":\"%s\",\"steps\":9000}", TODAY).andExpect(status().isOk());
        send("{\"date\":\"%s\"}", TODAY.minusDays(1)).andExpect(status().isOk());
        call(HttpMethod.GET, coachUrl(), coachJwt, null).andExpect(status().isOk()).andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].steps").value(9000)).andExpect(jsonPath("$.data[0].sleepMinutes").value(430));
    }

    @Test
    void habits_fillThemselvesIn_butNeverLowerATypedNumber() throws Exception {
        String steps = habit("{\"kind\":\"HABIT\",\"name\":\"Walk\",\"targetValue\":8000,\"unit\":\"km\",\"autoSource\":\"STEPS\"}");
        String sleep = habit("{\"kind\":\"HABIT\",\"name\":\"Sleep\",\"targetValue\":7,\"autoSource\":\"SLEEP\"}");
        String water = habit("{\"kind\":\"HABIT\",\"name\":\"Water\",\"targetValue\":3}");
        jdbc.update("UPDATE client_tasks SET created_at = now() - interval '2 days' WHERE coach_id = ?", coach.getId());
        call(HttpMethod.PUT, MINE, ashaJwt, "{\"days\":[{\"date\":\"" + TODAY + "\",\"steps\":8500,\"sleepMinutes\":400},"
                + "{\"date\":\"" + TODAY.minusDays(5) + "\",\"steps\":9999}]}").andExpect(status().isOk());

        tasks().andExpect(jsonPath("$.data[0].unit").value("steps")).andExpect(jsonPath("$.data[0].autoSource").value("STEPS"))
                .andExpect(jsonPath("$.data[0].logs", hasSize(1))) // not for a day before the habit was given
                .andExpect(jsonPath("$.data[0].logs[0].value").value(8500)).andExpect(jsonPath("$.data[0].logs[0].done").value(true))
                .andExpect(jsonPath("$.data[1].logs[0].value").value(6.7)).andExpect(jsonPath("$.data[1].logs[0].done").value(false))
                .andExpect(jsonPath("$.data[2].logs", hasSize(0)));

        call(HttpMethod.PUT, "/api/v1/portal/tasks/" + steps + "/log", ashaJwt, "{\"date\":\"" + TODAY + "\",\"value\":12000}").andExpect(status().isOk());
        send("{\"date\":\"%s\",\"steps\":8700,\"sleepMinutes\":450}", TODAY);
        tasks().andExpect(jsonPath("$.data[0].logs[0].value").value(12000)).andExpect(jsonPath("$.data[1].logs[0].done").value(true));
    }

    @Test
    void onlyAHabitWithATarget_canFillItselfIn() throws Exception {
        String url = "/api/v1/clients/" + asha.getId() + "/tasks";
        call(HttpMethod.POST, url, coachJwt, "{\"kind\":\"HABIT\",\"name\":\"Walk\",\"autoSource\":\"STEPS\"}")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.autoSource").doesNotExist());
        String template = JsonPath.read(call(HttpMethod.POST, "/api/v1/tasks", coachJwt,
                "{\"kind\":\"HABIT\",\"name\":\"Steps\",\"targetValue\":8000,\"autoSource\":\"STEPS\"}")
                .andReturn().getResponse().getContentAsString(), "$.data.id");
        call(HttpMethod.POST, "/api/v1/tasks/" + template + "/assign", coachJwt, "{\"clientIds\":[\"" + ravi.getId() + "\"]}")
                .andExpect(status().isCreated());
        call(HttpMethod.GET, "/api/v1/clients/" + ravi.getId() + "/tasks", coachJwt, null).andExpect(jsonPath("$.data[0].autoSource").value("STEPS"));
    }

    @Test
    void bounds_andWhoMaySee() throws Exception {
        send("{\"date\":\"%s\",\"steps\":200001}", TODAY).andExpect(status().isBadRequest());
        send("{\"date\":\"%s\",\"steps\":10}", TODAY.minusDays(31)).andExpect(status().isBadRequest());
        send("{\"date\":\"%s\",\"steps\":10}", TODAY.plusDays(2)).andExpect(status().isBadRequest());
        send("{\"date\":\"%s\",\"steps\":10}", TODAY).andExpect(status().isOk());
        call(HttpMethod.GET, coachUrl(), rivalJwt, null).andExpect(status().isNotFound());
        call(HttpMethod.GET, coachUrl(), ashaJwt, null).andExpect(status().isForbidden());
        call(HttpMethod.PUT, MINE, coachJwt, "{\"days\":[]}").andExpect(status().isForbidden());
        call(HttpMethod.PUT, MINE, null, "{\"days\":[]}").andExpect(status().isUnauthorized());
        call(HttpMethod.DELETE, MINE, ashaJwt, null).andExpect(status().isOk());
        call(HttpMethod.GET, coachUrl(), coachJwt, null).andExpect(jsonPath("$.data", hasSize(0)));
    }

    private ResultActions send(String day, LocalDate date) throws Exception {
        return call(HttpMethod.PUT, MINE, ashaJwt, "{\"days\":[" + day.formatted(date) + "]}");
    }

    private String coachUrl() {
        return "/api/v1/clients/" + asha.getId() + "/health";
    }

    private String habit(String body) throws Exception {
        return JsonPath.read(call(HttpMethod.POST, "/api/v1/clients/" + asha.getId() + "/tasks", coachJwt, body)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.data.id");
    }

    private ResultActions tasks() throws Exception {
        return call(HttpMethod.GET, "/api/v1/clients/" + asha.getId() + "/tasks", coachJwt, null).andExpect(status().isOk());
    }

    private ResultActions call(HttpMethod method, String url, String jwt, String body) throws Exception {
        var req = request(method, url);
        if (jwt != null) req.header("Authorization", "Bearer " + jwt);
        if (body != null) req.contentType(MediaType.APPLICATION_JSON).content(body);
        return mockMvc.perform(req);
    }

    private Coach coach(String phone) {
        return coachRepository.save(Coach.builder().phone(phone).name("Test Coach")
                .trialEndsAt(Instant.now().plusSeconds(14 * 24 * 3600L)).build());
    }

    private Client client(String phone, String name) {
        return clientRepository.save(Client.builder().coachId(coach.getId()).phone(phone).name(name).status(Client.Status.ACTIVE).build());
    }

    private void cleanup(String phone) {
        coachRepository.findByPhone(phone).ifPresent(c -> {
            for (String table : List.of("client_health_days", "client_task_logs", "client_tasks", "notification_logs", "clients")) {
                jdbc.update("DELETE FROM " + table + " WHERE coach_id = ?", c.getId());
            }
            coachRepository.delete(c);
        });
    }
}
