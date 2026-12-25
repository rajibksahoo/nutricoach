package com.nutricoach.messaging;

import com.jayway.jsonpath.JsonPath;
import com.nutricoach.AbstractIntegrationTest;
import com.nutricoach.client.entity.Client;
import com.nutricoach.client.repository.ClientRepository;
import com.nutricoach.coach.entity.Coach;
import com.nutricoach.coach.repository.CoachRepository;
import com.nutricoach.common.security.JwtService;
import com.nutricoach.messaging.service.MessageNotifier;
import com.nutricoach.messaging.service.ScheduledMessageSender;
import com.nutricoach.messaging.service.ScheduledMessageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Messages sent later, and the welcome series for new clients. */
class ScheduledMessageIntegrationTest extends AbstractIntegrationTest {

    private static final String LATER = "/api/v1/messages/scheduled", WELCOME = "/api/v1/messages/welcome";
    private static final String SERIES = """
            {"on":true,"messages":[{"day":0,"time":"09:00","content":"Welcome {name}!"},{"day":3,"time":"18:30","content":"How is it going?"}]}""";

    @MockitoBean MessageNotifier notifier;
    @Autowired ScheduledMessageSender sender;
    @Autowired ScheduledMessageService service;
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
        cleanup("9700098001");
        cleanup("9700098002");
        coach = coach("9700098001");
        Coach rival = coach("9700098002");
        coachJwt = jwtService.generateToken(coach.getPhone(), coach.getId(), "ROLE_COACH");
        rivalJwt = jwtService.generateToken(rival.getPhone(), rival.getId(), "ROLE_COACH");
        asha = client("9700098003", "Asha Rao");
        ravi = client("9700098004", "Ravi");
        ashaJwt = jwtService.generateClientToken(asha.getPhone(), asha.getId(), coach.getId());
    }

    // ── Send later ────────────────────────────────────────────────────────────

    @Test
    void schedule_sendsOnceItsTimeHasCome_andOnlyOnce() throws Exception {
        schedule(Instant.now().plus(2, ChronoUnit.HOURS), asha, ravi).andExpect(status().isCreated()).andExpect(jsonPath("$.data", hasSize(2)));
        sender.sendDue();
        assertThat(sent()).isEmpty();
        call(HttpMethod.GET, LATER, coachJwt, null).andExpect(jsonPath("$.data", hasSize(2)))
                .andExpect(jsonPath("$.data[*].clientName", containsInAnyOrder("Asha Rao", "Ravi")))
                .andExpect(jsonPath("$.data[0].source").value("COACH"));

        makeDue("1 minute");
        sender.sendDue();
        sender.sendDue();
        assertThat(sent()).containsExactlyInAnyOrder("Good luck Asha!", "Good luck Ravi!");
        verify(notifier).notifyClient(coach.getId(), asha.getId(), false);
        call(HttpMethod.GET, LATER, coachJwt, null).andExpect(jsonPath("$.data", hasSize(0)));
    }

    @Test
    void cancel_stopsIt() throws Exception {
        String id = JsonPath.read(schedule(Instant.now().plusSeconds(3600), asha).andReturn().getResponse().getContentAsString(), "$.data[0].id");
        call(HttpMethod.DELETE, LATER + "/" + id, rivalJwt, null).andExpect(status().isNotFound());
        call(HttpMethod.DELETE, LATER + "/" + id, coachJwt, null).andExpect(status().isOk());
        call(HttpMethod.DELETE, LATER + "/" + id, coachJwt, null).andExpect(status().isNotFound());
        makeDue("1 minute");
        sender.sendDue();
        assertThat(sent()).isEmpty();

        String other = JsonPath.read(schedule(Instant.now().plusSeconds(3600), asha).andReturn().getResponse().getContentAsString(), "$.data[0].id");
        makeDue("1 minute");
        sender.sendDue();
        call(HttpMethod.DELETE, LATER + "/" + other, coachJwt, null).andExpect(status().isConflict());
    }

    @Test
    void aLapsedPlanHoldsMessages_andAfterADayTheCoachIsToldInstead() throws Exception {
        schedule(Instant.now().plusSeconds(3600), asha);
        makeDue("1 hour");
        jdbc.update("UPDATE coaches SET trial_ends_at = now() - interval '1 day' WHERE id = ?", coach.getId());
        sender.sendDue();
        call(HttpMethod.GET, LATER, coachJwt, null).andExpect(jsonPath("$.data[0].status").value("WAITING"));
        makeDue("25 hours");
        sender.sendDue();
        call(HttpMethod.GET, LATER, coachJwt, null).andExpect(jsonPath("$.data[0].status").value("NOT_SENT"));
        assertThat(sent()).isEmpty();
    }

    @Test
    void oneMessageThatFails_doesNotHoldUpTheOthers() throws Exception {
        schedule(Instant.now().plusSeconds(3600), asha, ravi);
        makeDue("1 minute");
        doThrow(new IllegalStateException("boom")).when(notifier).notifyClient(any(), org.mockito.ArgumentMatchers.eq(asha.getId()), anyBoolean());
        sender.sendDue();
        assertThat(sent()).containsExactly("Good luck Ravi!");
        call(HttpMethod.GET, LATER, coachJwt, null).andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].status").value("NOT_SENT"));
    }

    @Test
    void schedule_rejectsWhatCannotBeSent() throws Exception {
        schedule(Instant.now().minusSeconds(60), asha).andExpect(status().isBadRequest());
        schedule(Instant.now().plus(400, ChronoUnit.DAYS), asha).andExpect(status().isBadRequest());
        String body = body(Instant.now().plusSeconds(3600), asha);
        call(HttpMethod.POST, LATER, coachJwt, body.replace("Good luck {name}!", " ")).andExpect(status().isBadRequest());
        call(HttpMethod.POST, LATER, coachJwt, body.replace("\"" + asha.getId() + "\"", "\"" + asha.getId() + "\",\"" + UUID.randomUUID() + "\""))
                .andExpect(status().isNotFound());
        call(HttpMethod.POST, LATER, rivalJwt, body).andExpect(status().isNotFound());
        call(HttpMethod.POST, LATER, ashaJwt, body).andExpect(status().isForbidden());
        call(HttpMethod.POST, LATER, null, body).andExpect(status().isUnauthorized());
        call(HttpMethod.GET, LATER, rivalJwt, null).andExpect(jsonPath("$.data", hasSize(0)));
    }

    // ── The welcome series ────────────────────────────────────────────────────

    @Test
    void welcome_isOffAtFirst_andSavingReplacesIt() throws Exception {
        call(HttpMethod.GET, WELCOME, coachJwt, null).andExpect(jsonPath("$.data.on").value(false)).andExpect(jsonPath("$.data.messages", hasSize(0)));
        service.startWelcomeSeries(asha);
        call(HttpMethod.PUT, WELCOME, coachJwt, SERIES).andExpect(status().isOk()).andExpect(jsonPath("$.data.messages[1].time").value("18:30"));
        call(HttpMethod.PUT, WELCOME, coachJwt, SERIES).andExpect(jsonPath("$.data.messages", hasSize(2)));
        call(HttpMethod.GET, LATER, coachJwt, null).andExpect(jsonPath("$.data", hasSize(0))); // only for later sign-ins

        call(HttpMethod.PUT, WELCOME, coachJwt, "{\"on\":true,\"messages\":[]}").andExpect(status().isBadRequest());
        call(HttpMethod.PUT, WELCOME, coachJwt, SERIES.replace("\"day\":3", "\"day\":91")).andExpect(status().isBadRequest());
        call(HttpMethod.PUT, WELCOME, ashaJwt, SERIES).andExpect(status().isForbidden());
        call(HttpMethod.GET, WELCOME, rivalJwt, null).andExpect(jsonPath("$.data.messages", hasSize(0)));
    }

    @Test
    void welcome_countsFromTheFirstSignIn() throws Exception {
        call(HttpMethod.PUT, WELCOME, coachJwt, SERIES);
        service.startWelcomeSeries(asha);
        sender.sendDue();
        assertThat(sent()).containsExactly("Welcome Asha!");
        call(HttpMethod.GET, LATER, coachJwt, null).andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].source").value("WELCOME"))
                .andExpect(jsonPath("$.data[0].sendAt").value(LocalDate.now().plusDays(3) + "T13:00:00Z")); // 18:30 in India
    }

    @Test
    void welcome_stopsWhenTurnedOff_orForInactiveClients_butNotTheCoachsOwnMessages() throws Exception {
        call(HttpMethod.PUT, WELCOME, coachJwt, SERIES);
        service.startWelcomeSeries(asha);
        service.startWelcomeSeries(ravi);
        jdbc.update("UPDATE clients SET status = 'INACTIVE' WHERE id = ?", ravi.getId());
        sender.sendDue();
        assertThat(sent()).containsExactly("Welcome Asha!");

        schedule(Instant.now().plusSeconds(3600), asha);
        call(HttpMethod.PUT, WELCOME, coachJwt, SERIES.replace("true", "false")).andExpect(jsonPath("$.data.messages", hasSize(2)));
        call(HttpMethod.GET, LATER, coachJwt, null).andExpect(jsonPath("$.data[*].source", contains("COACH")));
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private ResultActions schedule(Instant at, Client... clients) throws Exception {
        return call(HttpMethod.POST, LATER, coachJwt, body(at, clients));
    }

    private static String body(Instant at, Client... clients) {
        String ids = String.join("\",\"", java.util.Arrays.stream(clients).map(c -> c.getId().toString()).toList());
        return "{\"clientIds\":[\"" + ids + "\"],\"content\":\"Good luck {name}!\",\"sendAt\":\"" + at + "\"}";
    }

    private void makeDue(String ago) {
        jdbc.update("UPDATE scheduled_messages SET send_at = now() - ?::interval WHERE coach_id = ? AND status = 'WAITING'", ago, coach.getId());
    }

    private List<String> sent() {
        return jdbc.queryForList("SELECT content FROM messages WHERE coach_id = ?", String.class, coach.getId());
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
            for (String table : List.of("scheduled_messages", "welcome_messages", "messages", "notification_logs", "clients")) {
                jdbc.update("DELETE FROM " + table + " WHERE coach_id = ?", c.getId());
            }
            coachRepository.delete(c);
        });
    }
}
