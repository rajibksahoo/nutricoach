package com.nutricoach.notifications;

import com.jayway.jsonpath.JsonPath;
import com.nutricoach.AbstractIntegrationTest;
import com.nutricoach.client.entity.Client;
import com.nutricoach.client.repository.ClientRepository;
import com.nutricoach.coach.entity.Coach;
import com.nutricoach.coach.repository.CoachRepository;
import com.nutricoach.common.security.JwtService;
import com.nutricoach.notifications.entity.PushDevice;
import com.nutricoach.notifications.scheduler.CheckInReminderScheduler;
import com.nutricoach.notifications.scheduler.WorkoutReminderScheduler;
import com.nutricoach.notifications.service.FcmSender;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Registering a device, and what then reaches it. Only the calls to the push services are replaced. */
class PushIntegrationTest extends AbstractIntegrationTest {

    private static final String KEYS = """
            "p256dh":"BCVxsr7N_eNgVRqvHtD0zTZsEc6-VV-JvLexhqUzORcxaOzi6-AYWXvTBHm4bjyPjs7Vd8pZGH6SRpkNtoIAiw4",
            "auth":"BTBZMqHH6r4Tts7J_aSIgg\"""";
    private static final String COACH = "/api/v1/push";
    private static final String PORTAL = "/api/v1/portal/push";

    @Autowired MockMvc mockMvc;
    @Autowired CoachRepository coachRepository;
    @Autowired ClientRepository clientRepository;
    @Autowired JwtService jwtService;
    @Autowired JdbcTemplate jdbc;
    @Autowired WorkoutReminderScheduler workoutReminders;
    @Autowired CheckInReminderScheduler checkInReminders;
    @MockitoSpyBean WebPushSender webPush;
    @MockitoSpyBean FcmSender fcm;

    private Coach coach;
    private Client asha, ravi;
    private String coachJwt, rivalJwt, ashaJwt, raviJwt;

    @BeforeEach
    void setup() {
        cleanup("9700091001");
        cleanup("9700091002");
        coach = coach("9700091001");
        Coach rival = coach("9700091002");
        coachJwt = jwtService.generateToken(coach.getPhone(), coach.getId(), "ROLE_COACH");
        rivalJwt = jwtService.generateToken(rival.getPhone(), rival.getId(), "ROLE_COACH");
        asha = client("9700091003", "Asha");
        ravi = client("9700091004", "Ravi");
        ashaJwt = jwtService.generateClientToken(asha.getPhone(), asha.getId(), coach.getId());
        raviJwt = jwtService.generateClientToken(ravi.getPhone(), ravi.getId(), coach.getId());
        doReturn(Result.SENT).when(webPush).send(any(), any());
        doReturn(Result.SENT).when(fcm).send(any(), any());
    }

    // ── Devices ───────────────────────────────────────────────────────────────

    @Test
    void key_isGivenToBothSides() throws Exception {
        call(HttpMethod.GET, COACH + "/key", coachJwt, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.publicKey").isNotEmpty());
        call(HttpMethod.GET, PORTAL + "/key", ashaJwt, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.publicKey").isNotEmpty());
    }

    @Test
    void register_isRepeatable_andOnlyTheOwnerCanTurnItOff() throws Exception {
        String id = register(PORTAL, ashaJwt, web("asha"));
        assertThat(register(PORTAL, ashaJwt, web("asha"))).isEqualTo(id);
        String coachs = register(COACH, coachJwt, web("coach"));

        remove(PORTAL, raviJwt, id).andExpect(status().isNotFound());
        remove(COACH, coachJwt, id).andExpect(status().isNotFound());
        remove(COACH, rivalJwt, coachs).andExpect(status().isNotFound());
        remove(PORTAL, ashaJwt, coachs).andExpect(status().isNotFound());
        remove(PORTAL, ashaJwt, id).andExpect(status().isOk());
        remove(PORTAL, ashaJwt, id).andExpect(status().isNotFound());

        // On again after off: the same row, not a second one.
        assertThat(register(PORTAL, ashaJwt, web("asha"))).isEqualTo(id);
    }

    @Test
    void register_refusesBadInputAndTheWrongSide() throws Exception {
        for (String bad : List.of("{}", "{\"kind\":\"WEB\",\"address\":\"https://fcm.googleapis.com/x\"}",
                "{\"kind\":\"WEB\",\"address\":\"https://localhost/x\"," + KEYS + "}",
                "{\"kind\":\"ANDROID\",\"address\":\"\"}")) {
            call(HttpMethod.POST, PORTAL + "/devices", ashaJwt, bad).andExpect(status().isBadRequest());
        }
        call(HttpMethod.POST, PORTAL + "/devices", null, web("x")).andExpect(status().isUnauthorized());
        call(HttpMethod.POST, COACH + "/devices", null, web("x")).andExpect(status().isUnauthorized());
        call(HttpMethod.POST, COACH + "/devices", ashaJwt, web("x")).andExpect(status().isForbidden());
        call(HttpMethod.POST, PORTAL + "/devices", coachJwt, web("x")).andExpect(status().isForbidden());
    }

    @Test
    void aBrowserThatChangesHands_stopsGettingThePreviousPersonsAlerts() throws Exception {
        register(PORTAL, ashaJwt, web("shared"));
        register(PORTAL, raviJwt, web("shared"));

        coachWrites(asha);
        awaitLog(asha, "NEW_MESSAGE", "WHATSAPP");
        verify(webPush, never()).send(any(), any());
    }

    @Test
    void onlyTheNewestTenDevicesAreKept() throws Exception {
        for (int i = 0; i < 12; i++) register(PORTAL, ashaJwt, web("many-" + i));
        assertThat(jdbc.queryForList("""
                SELECT address FROM push_devices WHERE client_id = ? AND deleted_at IS NULL""", String.class, asha.getId()))
                .hasSize(10).noneMatch(a -> a.endsWith("many-0") || a.endsWith("many-1"));
    }

    // ── Messages ──────────────────────────────────────────────────────────────

    @Test
    void coachIsToldOnce_untilTheyReadTheChat() throws Exception {
        register(COACH, coachJwt, web("coach"));

        clientWrites("My knee hurts");
        clientWrites("Should I rest?");
        PushMessage alert = onlyPush();
        assertThat(alert.title()).isEqualTo("New message from Asha");
        assertThat(alert.path()).isEqualTo("/messages?client=" + asha.getId());
        assertThat(alert.body()).doesNotContain("knee");

        call(HttpMethod.GET, "/api/v1/messages/clients/" + asha.getId(), coachJwt, null).andExpect(status().isOk());
        clientWrites("Thanks");
        verify(webPush, timeout(5_000).times(2)).send(any(), any());
    }

    @Test
    void aClientMessage_reachesOnlyTheirOwnCoach() throws Exception {
        register(COACH, rivalJwt, web("rival"));
        register(PORTAL, ashaJwt, web("asha"));
        clientWrites("Hi");
        Thread.sleep(1_000);
        verify(webPush, never()).send(any(), any());
        assertThat(logs(asha)).isEmpty();
    }

    @Test
    void clientWithPush_isNotSentWhatsAppToo() throws Exception {
        register(PORTAL, ashaJwt, web("asha"));
        register(PORTAL, ashaJwt, "{\"kind\":\"ANDROID\",\"address\":\"phone-token\"}");
        coachWrites(asha);

        awaitLog(asha, "NEW_MESSAGE", "PUSH");
        verify(webPush).send(any(), eq(PushMessage.FROM_COACH));
        verify(fcm).send(argThat(d -> d.getKind() == PushDevice.Kind.ANDROID
                && d.getAddress().equals("phone-token")), eq(PushMessage.FROM_COACH));
        assertThat(logs(asha)).containsExactly("NEW_MESSAGE PUSH SENT");
    }

    @Test
    void aDeadDevice_isForgotten_andWhatsAppIsUsedInstead() throws Exception {
        register(PORTAL, ashaJwt, web("asha"));
        doReturn(Result.GONE).when(webPush).send(any(), any());
        coachWrites(asha);

        awaitLog(asha, "NEW_MESSAGE", "WHATSAPP");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM push_devices WHERE client_id = ? AND deleted_at IS NULL",
                Integer.class, asha.getId())).isZero();
    }

    @Test
    void aPushServiceOutage_fallsBackToWhatsApp_andKeepsTheDevice() throws Exception {
        register(PORTAL, ashaJwt, web("asha"));
        doReturn(Result.FAILED).when(webPush).send(any(), any());
        coachWrites(asha);

        awaitLog(asha, "NEW_MESSAGE", "WHATSAPP");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM push_devices WHERE client_id = ? AND deleted_at IS NULL",
                Integer.class, asha.getId())).isOne();
    }

    // ── Reminders ─────────────────────────────────────────────────────────────

    @Test
    void workoutReminder_goesOnceToClientsWithSomethingLeftToday() throws Exception {
        register(PORTAL, ashaJwt, web("asha"));
        UUID legs = workout("Leg Day");
        UUID core = workout("Core");
        schedule(ravi, legs, LocalDate.now()); // no push
        schedule(asha, legs, LocalDate.now().plusDays(1));
        workoutReminders.sendWorkoutReminders();
        verify(webPush, never()).send(any(), any());

        schedule(asha, legs, LocalDate.now());
        schedule(asha, core, LocalDate.now());
        complete(core);
        workoutReminders.sendWorkoutReminders();
        workoutReminders.sendWorkoutReminders();
        PushMessage reminder = onlyPush();
        assertThat(reminder.title()).isEqualTo("Today's workout");
        assertThat(reminder.body()).isEqualTo("Leg Day");
        assertThat(logs(asha)).containsExactly("WORKOUT_REMINDER PUSH SENT");
        assertThat(logs(ravi)).isEmpty();
    }

    @Test
    void workoutReminder_skipsFinishedWorkoutsAndClientsNoLongerCoached() throws Exception {
        register(PORTAL, ashaJwt, web("asha"));
        UUID legs = workout("Leg Day");
        schedule(asha, legs, LocalDate.now());

        jdbc.update("UPDATE clients SET status = 'INACTIVE' WHERE id = ?", asha.getId());
        workoutReminders.sendWorkoutReminders();
        jdbc.update("UPDATE clients SET status = 'ONBOARDING' WHERE id = ?", asha.getId());
        complete(legs);
        workoutReminders.sendWorkoutReminders();
        verify(webPush, never()).send(any(), any());

        jdbc.update("DELETE FROM client_workout_completions WHERE client_id = ?", asha.getId());
        workoutReminders.sendWorkoutReminders();
        verify(webPush).send(any(), any());
    }

    @Test
    void checkInReminder_usesPushWhenOn() throws Exception {
        register(PORTAL, ashaJwt, web("asha"));
        checkInReminders.sendCheckInReminders();
        checkInReminders.sendCheckInReminders();
        assertThat(logs(asha)).containsExactly("CHECK_IN_REMINDER PUSH SENT");
        assertThat(logs(ravi)).containsExactly("CHECK_IN_REMINDER WHATSAPP SENT");
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private PushMessage onlyPush() throws Exception {
        ArgumentCaptor<PushMessage> message = ArgumentCaptor.forClass(PushMessage.class);
        verify(webPush, timeout(5_000)).send(any(), message.capture());
        Thread.sleep(700); // a second one would have arrived by now
        verify(webPush, times(1)).send(any(), any());
        return message.getValue();
    }

    private void awaitLog(Client client, String type, String channel) {
        org.awaitility.Awaitility.await().untilAsserted(() ->
                assertThat(logs(client)).contains(type + " " + channel + " SENT"));
    }

    private List<String> logs(Client client) {
        return jdbc.queryForList("SELECT type || ' ' || channel || ' ' || status FROM notification_logs WHERE client_id = ?",
                String.class, client.getId());
    }

    private void clientWrites(String text) throws Exception {
        call(HttpMethod.POST, "/api/v1/portal/messages", ashaJwt, "{\"content\":\"" + text + "\"}")
                .andExpect(status().isCreated());
    }

    private void coachWrites(Client to) throws Exception {
        call(HttpMethod.POST, "/api/v1/messages/clients/" + to.getId(), coachJwt, "{\"content\":\"Hello\"}")
                .andExpect(status().isCreated());
    }

    private UUID workout(String name) throws Exception {
        String body = call(HttpMethod.POST, "/api/v1/library/workouts", coachJwt,
                "{\"name\":\"" + name + "\",\"tags\":[]}").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(body, "$.data.id"));
    }

    private void schedule(Client client, UUID workout, LocalDate date) {
        jdbc.update("""
                INSERT INTO client_workout_schedules (id, coach_id, client_id, workout_id, scheduled_date)
                VALUES (gen_random_uuid(), ?, ?, ?, ?)""", coach.getId(), client.getId(), workout, date);
    }

    private void complete(UUID workout) {
        jdbc.update("""
                INSERT INTO client_workout_completions (id, coach_id, client_id, workout_id, workout_date, completed_at)
                VALUES (gen_random_uuid(), ?, ?, ?, ?, now())""", coach.getId(), asha.getId(), workout, LocalDate.now());
    }

    private static String web(String name) {
        return "{\"kind\":\"WEB\",\"address\":\"https://fcm.googleapis.com/fcm/send/" + name + "\"," + KEYS + "}";
    }

    private String register(String side, String jwt, String body) throws Exception {
        return JsonPath.read(call(HttpMethod.POST, side + "/devices", jwt, body).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.data.id");
    }

    private ResultActions remove(String side, String jwt, String id) throws Exception {
        return call(HttpMethod.DELETE, side + "/devices/" + id, jwt, null);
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
            for (String table : List.of("push_devices", "notification_logs", "messages", "client_workout_completions",
                    "client_workout_schedules", "workouts", "clients")) {
                jdbc.update("DELETE FROM " + table + " WHERE coach_id = ?", c.getId());
            }
            coachRepository.delete(c);
        });
    }
}
