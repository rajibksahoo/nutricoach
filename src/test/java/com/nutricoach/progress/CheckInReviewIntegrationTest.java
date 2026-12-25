package com.nutricoach.progress;

import com.jayway.jsonpath.JsonPath;
import com.nutricoach.AbstractIntegrationTest;
import com.nutricoach.client.entity.Client;
import com.nutricoach.client.repository.ClientRepository;
import com.nutricoach.coach.entity.Coach;
import com.nutricoach.coach.repository.CoachRepository;
import com.nutricoach.common.security.JwtService;
import com.nutricoach.notifications.service.PushMessage;
import com.nutricoach.notifications.service.PushSender.Result;
import com.nutricoach.notifications.service.WebPushSender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** A client's check-in, from sending it to reading the coach's reply. */
class CheckInReviewIntegrationTest extends AbstractIntegrationTest {

    private static final String PORTAL = "/api/v1/portal/check-ins";
    private static final String TO_REVIEW = "/api/v1/check-ins/to-review";
    private static final String DASHBOARD = "/api/v1/coach/dashboard/overview";
    private static final LocalDate TODAY = LocalDate.now();

    @Autowired MockMvc mockMvc;
    @Autowired CoachRepository coachRepository;
    @Autowired ClientRepository clientRepository;
    @Autowired JwtService jwtService;
    @Autowired JdbcTemplate jdbc;
    @MockitoSpyBean WebPushSender webPush;

    private Coach coach;
    private Client asha, ravi;
    private String coachJwt, rivalJwt, ashaJwt, raviJwt;

    @BeforeEach
    void setup() {
        cleanup("9700095001");
        cleanup("9700095002");
        coach = coach("9700095001");
        Coach rival = coach("9700095002");
        coachJwt = jwtService.generateToken(coach.getPhone(), coach.getId(), "ROLE_COACH");
        rivalJwt = jwtService.generateToken(rival.getPhone(), rival.getId(), "ROLE_COACH");
        asha = client("9700095003", "Asha");
        ravi = client("9700095004", "Ravi");
        ashaJwt = jwtService.generateClientToken(asha.getPhone(), asha.getId(), coach.getId());
        raviJwt = jwtService.generateClientToken(ravi.getPhone(), ravi.getId(), coach.getId());
        doReturn(Result.SENT).when(webPush).send(any(), any());
    }

    // ── The list ──────────────────────────────────────────────────────────────

    @Test
    void toReview_hasOnlyWhatClientsSent_longestWaitingFirst() throws Exception {
        String ravis = send(raviJwt, TODAY);
        String ashas = send(ashaJwt, TODAY);
        call(HttpMethod.POST, "/api/v1/clients/" + asha.getId() + "/check-ins", coachJwt,
                "{\"checkInDate\":\"" + TODAY.minusDays(1) + "\"}").andExpect(status().isCreated());

        call(HttpMethod.GET, TO_REVIEW, coachJwt, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].id", contains(ravis, ashas)))
                .andExpect(jsonPath("$.data[0].clientName").value("Ravi"))
                .andExpect(jsonPath("$.data[0].sentAt").isNotEmpty());
        call(HttpMethod.GET, TO_REVIEW, rivalJwt, null).andExpect(jsonPath("$.data", hasSize(0)));
    }

    @Test
    void toReview_forgetsRemovedCheckInsAndClients() throws Exception {
        String ravis = send(raviJwt, TODAY);
        send(ashaJwt, TODAY);
        call(HttpMethod.DELETE, "/api/v1/clients/" + ravi.getId() + "/check-ins/" + ravis, coachJwt, null)
                .andExpect(status().isOk());
        String ashas = JsonPath.read(call(HttpMethod.GET, TO_REVIEW, coachJwt, null)
                .andExpect(jsonPath("$.data", hasSize(1))).andReturn().getResponse().getContentAsString(), "$.data[0].id");
        call(HttpMethod.DELETE, "/api/v1/clients/" + asha.getId(), coachJwt, null).andExpect(status().isOk());

        call(HttpMethod.GET, TO_REVIEW, coachJwt, null).andExpect(jsonPath("$.data", hasSize(0)));
        call(HttpMethod.GET, DASHBOARD, coachJwt, null).andExpect(jsonPath("$.data.counts.checkInsToReview").value(0));
        review(ashas, coachJwt, "{}").andExpect(status().isNotFound());
    }

    @Test
    void dashboard_pointsToTheLongestWaitingOfEachClient() throws Exception {
        send(ashaJwt, TODAY.minusDays(1));
        String second = send(ashaJwt, TODAY);

        call(HttpMethod.GET, DASHBOARD, coachJwt, null)
                .andExpect(jsonPath("$.data.counts.checkInsToReview").value(2))
                .andExpect(jsonPath("$.data.actionQueue[0].type").value("CHECKIN_TO_REVIEW"))
                .andExpect(jsonPath("$.data.actionQueue[0].title").value("Sent 2 check-ins"))
                .andExpect(jsonPath("$.data.actionQueue[0].detail").value("80% adherence"))
                .andExpect(jsonPath("$.data.actionQueue[?(@.type=='CHECKIN_TO_REVIEW')]", hasSize(1)));

        review(second, coachJwt, "{}").andExpect(status().isOk());
        call(HttpMethod.GET, DASHBOARD, coachJwt, null)
                .andExpect(jsonPath("$.data.counts.checkInsToReview").value(1))
                .andExpect(jsonPath("$.data.actionQueue[0].title").value("Sent a check-in"));
    }

    // ── One check-in ──────────────────────────────────────────────────────────

    @Test
    void review_comparesWithThePreviousCheckIn() throws Exception {
        LocalDate previous = TODAY.minusDays(8), sent = TODAY.minusDays(1);
        send(ashaJwt, previous);
        weight(TODAY.minusDays(9), "65.5");
        weight(TODAY.minusDays(5), "64.8");
        weight(TODAY.minusDays(2), "64.2");
        weight(TODAY, "70"); // after the check-in
        photo(TODAY.minusDays(20), "FRONT");
        photo(TODAY.minusDays(9), "FRONT");
        photo(TODAY.minusDays(3), "FRONT");
        photo(TODAY.minusDays(3), "SIDE");
        UUID legs = workout("Leg Day"), core = workout("Core");
        schedule(legs, previous); // before this period
        schedule(legs, TODAY.minusDays(6));
        schedule(core, TODAY.minusDays(4));
        complete(legs, TODAY.minusDays(6));
        complete(core, TODAY.minusDays(5)); // on a day it was not planned for
        String id = send(ashaJwt, sent);

        call(HttpMethod.GET, "/api/v1/check-ins/" + id + "/review", coachJwt, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.clientName").value("Asha"))
                .andExpect(jsonPath("$.data.checkIn.clientNotes").value("Struggled with dinners"))
                .andExpect(jsonPath("$.data.previousDate").value(previous.toString()))
                .andExpect(jsonPath("$.data.previousAdherencePercent").value(80))
                .andExpect(jsonPath("$.data.from").value(previous.plusDays(1).toString()))
                .andExpect(jsonPath("$.data.weight.kg").value(64.2))
                .andExpect(jsonPath("$.data.weight.previousKg").value(65.5))
                .andExpect(jsonPath("$.data.workouts.planned").value(2))
                .andExpect(jsonPath("$.data.workouts.done").value(1))
                .andExpect(jsonPath("$.data.workouts.extra").value(1))
                .andExpect(jsonPath("$.data.workouts.missed[*].name").value("Core"))
                .andExpect(jsonPath("$.data.photos[*].photoType", contains("FRONT", "SIDE")))
                .andExpect(jsonPath("$.data.photos[0].downloadUrl").isNotEmpty())
                .andExpect(jsonPath("$.data.previousPhotos[*].loggedDate").value(TODAY.minusDays(9).toString()));
    }

    @Test
    void review_ofAFirstCheckIn_coversAWeek_andAWorkoutStillOpenTodayIsNotMissed() throws Exception {
        weight(TODAY.minusDays(30), "65.5");
        photo(TODAY.minusDays(30), "FRONT");
        schedule(workout("Leg Day"), TODAY);
        String id = send(ashaJwt, TODAY);

        call(HttpMethod.GET, "/api/v1/check-ins/" + id + "/review", coachJwt, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.previousDate").doesNotExist())
                .andExpect(jsonPath("$.data.from").value(TODAY.minusDays(6).toString()))
                // The last known weight is shown with its date, and is not called a change.
                .andExpect(jsonPath("$.data.weight.kg").value(65.5))
                .andExpect(jsonPath("$.data.weight.date").value(TODAY.minusDays(30).toString()))
                .andExpect(jsonPath("$.data.weight.previousKg").doesNotExist())
                .andExpect(jsonPath("$.data.workouts.planned").value(0))
                .andExpect(jsonPath("$.data.workouts.missed", hasSize(0)))
                .andExpect(jsonPath("$.data.photos", hasSize(0)))
                .andExpect(jsonPath("$.data.previousPhotos", hasSize(0)));
    }

    // ── Reviewing ─────────────────────────────────────────────────────────────

    @Test
    void reply_reachesTheClient_once() throws Exception {
        register("/api/v1/portal/push", ashaJwt, "asha");
        String id = send(ashaJwt, TODAY);

        review(id, coachJwt, "{\"reply\":\" Plan dinners on Sunday. \"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.coachNotes").value("Plan dinners on Sunday."))
                .andExpect(jsonPath("$.data.clientNotes").value("Struggled with dinners"));
        review(id, coachJwt, "{\"reply\":\"Plan dinners on Sunday.\"}").andExpect(status().isOk());
        // From another device, with an old list still open.
        review(id, coachJwt, "{\"reply\":\"Well done\"}").andExpect(status().isConflict());
        // Correcting it is not a second reply.
        call(HttpMethod.PUT, "/api/v1/clients/" + asha.getId() + "/check-ins/" + id, coachJwt,
                "{\"coachNotes\":\"Plan dinners on Saturday.\"}").andExpect(status().isOk());

        PushMessage alert = onlyPush();
        assertThat(alert.title()).isEqualTo("Your coach replied to your check-in");
        assertThat(alert.path()).isEqualTo("/portal/check-ins?reply=" + id);
        assertThat(alert.body()).doesNotContain("dinners");
        call(HttpMethod.GET, PORTAL, ashaJwt, null)
                .andExpect(jsonPath("$.data[0].coachNotes").value("Plan dinners on Saturday."));
        call(HttpMethod.GET, TO_REVIEW, coachJwt, null).andExpect(jsonPath("$.data", hasSize(0)));
    }

    @Test
    void doneWithoutAReply_leavesTheList_andStaysQuiet() throws Exception {
        register("/api/v1/portal/push", ashaJwt, "asha");
        String id = send(ashaJwt, TODAY);
        review(id, coachJwt, "{\"reply\":\"  \"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.coachNotes").doesNotExist());

        call(HttpMethod.GET, TO_REVIEW, coachJwt, null).andExpect(jsonPath("$.data", hasSize(0)));
        Thread.sleep(700);
        verify(webPush, never()).send(any(), any());
    }

    @Test
    void replyingFromTheClientsHistory_countsAsReviewed_andTellsTheClient() throws Exception {
        register("/api/v1/portal/push", ashaJwt, "asha");
        String id = send(ashaJwt, TODAY);
        call(HttpMethod.PUT, "/api/v1/clients/" + asha.getId() + "/check-ins/" + id, coachJwt,
                "{\"coachNotes\":\"Good week\"}").andExpect(status().isOk());

        call(HttpMethod.GET, TO_REVIEW, coachJwt, null).andExpect(jsonPath("$.data", hasSize(0)));
        assertThat(onlyPush().path()).isEqualTo("/portal/check-ins?reply=" + id);
    }

    @Test
    void coachIsToldWhenAClientChecksIn_butNotWhenTheyTypeOneInThemselves() throws Exception {
        register("/api/v1/push", coachJwt, "coach");
        register("/api/v1/portal/push", ashaJwt, "asha");
        call(HttpMethod.POST, "/api/v1/clients/" + asha.getId() + "/check-ins", coachJwt,
                "{\"checkInDate\":\"" + TODAY.minusDays(1) + "\",\"coachNotes\":\"Met in person\"}").andExpect(status().isCreated());
        send(ashaJwt, TODAY);
        call(HttpMethod.POST, PORTAL, ashaJwt, "{\"checkInDate\":\"" + TODAY + "\"}").andExpect(status().isConflict());

        PushMessage alert = onlyPush();
        assertThat(alert.title()).isEqualTo("Asha sent a check-in");
        assertThat(alert.path()).isEqualTo("/check-ins?client=" + asha.getId());
        assertThat(jdbc.queryForList("SELECT type FROM notification_logs WHERE coach_id = ?", String.class, coach.getId()))
                .containsExactly("CHECK_IN_SENT");
    }

    @Test
    void onlyTheClientsOwnCoachCanReview() throws Exception {
        String id = send(ashaJwt, TODAY);
        for (HttpMethod method : List.of(HttpMethod.GET, HttpMethod.PUT)) {
            String body = method == HttpMethod.PUT ? "{\"reply\":\"Hi\"}" : null;
            call(method, "/api/v1/check-ins/" + id + "/review", rivalJwt, body).andExpect(status().isNotFound());
            call(method, "/api/v1/check-ins/" + UUID.randomUUID() + "/review", coachJwt, body).andExpect(status().isNotFound());
            call(method, "/api/v1/check-ins/" + id + "/review", ashaJwt, body).andExpect(status().isForbidden());
            call(method, "/api/v1/check-ins/" + id + "/review", null, body).andExpect(status().isUnauthorized());
        }
        call(HttpMethod.GET, TO_REVIEW, ashaJwt, null).andExpect(status().isForbidden());
        call(HttpMethod.GET, TO_REVIEW, null, null).andExpect(status().isUnauthorized());
        review(id, coachJwt, "{\"reply\":\"" + "x".repeat(1001) + "\"}").andExpect(status().isBadRequest());
        call(HttpMethod.GET, TO_REVIEW, coachJwt, null).andExpect(jsonPath("$.data", hasSize(1)));
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private String send(String jwt, LocalDate date) throws Exception {
        return JsonPath.read(call(HttpMethod.POST, PORTAL, jwt, "{\"checkInDate\":\"" + date
                + "\",\"adherencePercent\":80,\"clientNotes\":\"Struggled with dinners\"}").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.data.id");
    }

    private ResultActions review(String id, String jwt, String body) throws Exception {
        return call(HttpMethod.PUT, "/api/v1/check-ins/" + id + "/review", jwt, body);
    }

    private void weight(LocalDate date, String kg) throws Exception {
        call(HttpMethod.POST, "/api/v1/portal/progress", ashaJwt,
                "{\"loggedDate\":\"" + date + "\",\"weightKg\":" + kg + "}").andExpect(status().isCreated());
    }

    private void photo(LocalDate date, String type) throws Exception {
        call(HttpMethod.POST, "/api/v1/portal/progress/photos", ashaJwt, "{\"loggedDate\":\"" + date
                + "\",\"photoType\":\"" + type + "\",\"contentType\":\"image/jpeg\"}").andExpect(status().isCreated());
    }

    private UUID workout(String name) throws Exception {
        return UUID.fromString(JsonPath.read(call(HttpMethod.POST, "/api/v1/library/workouts", coachJwt,
                "{\"name\":\"" + name + "\",\"tags\":[]}").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.data.id"));
    }

    private void schedule(UUID workout, LocalDate date) {
        jdbc.update("""
                INSERT INTO client_workout_schedules (id, coach_id, client_id, workout_id, scheduled_date)
                VALUES (gen_random_uuid(), ?, ?, ?, ?)""", coach.getId(), asha.getId(), workout, date);
    }

    private void complete(UUID workout, LocalDate date) {
        jdbc.update("""
                INSERT INTO client_workout_completions (id, coach_id, client_id, workout_id, workout_date, completed_at)
                VALUES (gen_random_uuid(), ?, ?, ?, ?, now())""", coach.getId(), asha.getId(), workout, date);
    }

    private void register(String side, String jwt, String name) throws Exception {
        call(HttpMethod.POST, side + "/devices", jwt, """
                {"kind":"WEB","address":"https://fcm.googleapis.com/fcm/send/%s",
                 "p256dh":"BCVxsr7N_eNgVRqvHtD0zTZsEc6-VV-JvLexhqUzORcxaOzi6-AYWXvTBHm4bjyPjs7Vd8pZGH6SRpkNtoIAiw4",
                 "auth":"BTBZMqHH6r4Tts7J_aSIgg"}""".formatted("review-" + name)).andExpect(status().isCreated());
    }

    private PushMessage onlyPush() throws Exception {
        ArgumentCaptor<PushMessage> message = ArgumentCaptor.forClass(PushMessage.class);
        verify(webPush, timeout(5_000)).send(any(), message.capture());
        Thread.sleep(700); // a second one would have arrived by now
        verify(webPush, times(1)).send(any(), any());
        return message.getValue();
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

    private Client client(String phone, String name) {
        return clientRepository.save(Client.builder().coachId(coach.getId()).phone(phone).name(name)
                .status(Client.Status.ACTIVE).build());
    }

    private void cleanup(String phone) {
        coachRepository.findByPhone(phone).ifPresent(c -> {
            for (String table : List.of("push_devices", "notification_logs", "check_ins", "progress_photos", "progress_logs",
                    "client_workout_completions", "client_workout_schedules", "workouts", "clients")) {
                jdbc.update("DELETE FROM " + table + " WHERE coach_id = ?", c.getId());
            }
            coachRepository.delete(c);
        });
    }
}
