package com.nutricoach.payments;

import com.jayway.jsonpath.JsonPath;
import com.nutricoach.AbstractIntegrationTest;
import com.nutricoach.client.entity.Client;
import com.nutricoach.client.repository.ClientRepository;
import com.nutricoach.coach.entity.Coach;
import com.nutricoach.coach.repository.CoachRepository;
import com.nutricoach.common.security.JwtService;
import com.nutricoach.notifications.scheduler.PaymentReminderScheduler;
import com.nutricoach.payments.service.PaymentNotifier;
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

/** What a client owes: asking for it, paying it, confirming it, renewing it, and the reminders. */
class PaymentsIntegrationTest extends AbstractIntegrationTest {

    private static final LocalDate TODAY = LocalDate.now();

    @Autowired MockMvc mockMvc;
    @Autowired CoachRepository coachRepository;
    @Autowired ClientRepository clientRepository;
    @Autowired JwtService jwtService;
    @Autowired JdbcTemplate jdbc;
    @Autowired PaymentReminderScheduler scheduler;

    private Coach coach;
    private Client asha, ravi;
    private String coachJwt, rivalJwt, ashaJwt, raviJwt;

    @BeforeEach
    void setup() {
        cleanup("9700092001");
        cleanup("9700092002");
        coach = coach("9700092001");
        Coach rival = coach("9700092002");
        coachJwt = jwtService.generateToken(coach.getPhone(), coach.getId(), "ROLE_COACH");
        rivalJwt = jwtService.generateToken(rival.getPhone(), rival.getId(), "ROLE_COACH");
        asha = client("9700092003", "Asha");
        ravi = client("9700092004", "Ravi");
        ashaJwt = jwtService.generateClientToken(asha.getPhone(), asha.getId(), coach.getId());
        raviJwt = jwtService.generateClientToken(ravi.getPhone(), ravi.getId(), coach.getId());
    }

    @Test
    void packages_areThePriceList() throws Exception {
        String gold = id(post("/api/v1/packages", coachJwt, "{\"name\":\"Gold\",\"amountPaise\":500000,\"repeatMonths\":1}"));
        put("/api/v1/packages/" + gold, coachJwt, "{\"name\":\"Gold plus\",\"amountPaise\":600000}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.amountPaise").value(600000))
                .andExpect(jsonPath("$.data.repeatMonths").doesNotExist());
        get("/api/v1/packages", rivalJwt).andExpect(jsonPath("$.data", hasSize(0)));
        put("/api/v1/packages/" + gold, rivalJwt, "{\"name\":\"Mine\",\"amountPaise\":100}").andExpect(status().isNotFound());
        delete("/api/v1/packages/" + gold, rivalJwt).andExpect(status().isNotFound());
        delete("/api/v1/packages/" + gold, coachJwt).andExpect(status().isOk());
        get("/api/v1/packages", coachJwt).andExpect(jsonPath("$.data", hasSize(0)));
    }

    @Test
    void upiId_isCheckedAndCanBeRemoved() throws Exception {
        put("/api/v1/coach/me", coachJwt, "{\"upiId\":\"not a upi id\"}").andExpect(status().isBadRequest());
        put("/api/v1/coach/me", coachJwt, "{\"upiId\":\"coach@gmail.com\"}").andExpect(status().isBadRequest());
        put("/api/v1/coach/me", coachJwt, "{\"upiId\":\"asha.fit-1@okhdfcbank\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.upiId").value("asha.fit-1@okhdfcbank"));
        put("/api/v1/coach/me", coachJwt, "{\"name\":\"Meera\"}").andExpect(jsonPath("$.data.upiId").value("asha.fit-1@okhdfcbank"));
        put("/api/v1/coach/me", coachJwt, "{\"upiId\":\"\"}").andExpect(jsonPath("$.data.upiId").doesNotExist());
    }

    @Test
    void client_seesHowToPay() throws Exception {
        ask(asha, TODAY.plusDays(10), 1);
        get("/api/v1/portal/payments", ashaJwt).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.upiId").doesNotExist())
                .andExpect(jsonPath("$.data.payments[0].upiLink").doesNotExist());

        put("/api/v1/coach/me", coachJwt, "{\"upiId\":\"meera@okaxis\",\"businessName\":\"Meera & Co\"}");
        get("/api/v1/portal/payments", ashaJwt)
                .andExpect(jsonPath("$.data.payeeName").value("Meera & Co"))
                .andExpect(jsonPath("$.data.payments[0].amountPaise").value(250050))
                .andExpect(jsonPath("$.data.payments[0].upiLink").value(
                        "upi://pay?pa=meera@okaxis&pn=Meera%20%26%20Co&am=2500.50&cu=INR&tn=Coaching%20monthly"));
    }

    @Test
    void repeatingPayment_isRenewedWhenPaid_andUndoTakesItBack() throws Exception {
        LocalDate due = LocalDate.of(2026, 1, 31);
        String january = ask(asha, due, 1);
        paid(january).andExpect(status().isOk()).andExpect(jsonPath("$.data.paidOn").value(TODAY.toString()));
        paid(january).andExpect(status().isConflict());
        clientPayments().andExpect(jsonPath("$.data", hasSize(2)))
                .andExpect(jsonPath("$.data[0].dueOn").value("2026-02-28"))
                .andExpect(jsonPath("$.data[1].id").value(january));

        // Saving the February one as it is must not make the 28th the renewal day.
        String february = JsonPath.read(clientPayments().andReturn().getResponse().getContentAsString(), "$.data[0].id");
        put("/api/v1/payments/" + february, coachJwt, body(LocalDate.of(2026, 2, 28), 1)).andExpect(status().isOk());
        paid(february);
        clientPayments().andExpect(jsonPath("$.data[0].dueOn").value("2026-03-31"));

        delete("/api/v1/payments/" + january + "/paid", coachJwt).andExpect(status().isConflict());
        delete("/api/v1/payments/" + february + "/paid", coachJwt).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paidOn").doesNotExist());
        delete("/api/v1/payments/" + february + "/paid", coachJwt).andExpect(status().isConflict());
        clientPayments().andExpect(jsonPath("$.data", hasSize(2)));
        // Paying it again works although a renewal of it existed before.
        paid(february).andExpect(status().isOk());
        clientPayments().andExpect(jsonPath("$.data", hasSize(3)));
    }

    @Test
    void paidOnce_isNotRenewed_andPaidOnesStayAsTheyAre() throws Exception {
        String once = ask(asha, TODAY, null);
        paid(once);
        clientPayments().andExpect(jsonPath("$.data", hasSize(1)));
        put("/api/v1/payments/" + once, coachJwt, body(TODAY, null)).andExpect(status().isConflict());
        delete("/api/v1/payments/" + once, coachJwt).andExpect(status().isConflict());

        String open = ask(asha, TODAY, 3);
        delete("/api/v1/payments/" + open, coachJwt).andExpect(status().isOk());
        clientPayments().andExpect(jsonPath("$.data", hasSize(1)));
    }

    @Test
    void reporting_tellsTheCoachButDoesNotMarkItPaid() throws Exception {
        String payment = ask(asha, TODAY.plusDays(5), 1);
        put("/api/v1/portal/payments/" + payment + "/reported", raviJwt, null).andExpect(status().isNotFound());
        put("/api/v1/portal/payments/" + payment + "/reported", ashaJwt, null).andExpect(status().isOk());
        put("/api/v1/portal/payments/" + payment + "/reported", ashaJwt, null).andExpect(status().isOk());

        clientPayments().andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].paidOn").doesNotExist())
                .andExpect(jsonPath("$.data[0].reportedAt").isNotEmpty());
        overview().andExpect(jsonPath("$.data.counts.paymentsDue").value(1))
                .andExpect(jsonPath("$.data.actionQueue[0].type").value("PAYMENT_DUE"))
                .andExpect(jsonPath("$.data.actionQueue[0].title").value("Says they paid ₹2,500.50"));

        delete("/api/v1/payments/" + payment + "/reported", coachJwt).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reportedAt").doesNotExist());
        overview().andExpect(jsonPath("$.data.counts.paymentsDue").value(0));
    }

    @Test
    void overview_listsWhatIsOpenAndAddsUpTheMonth() throws Exception {
        ask(ravi, TODAY.plusDays(20), null);
        ask(asha, TODAY.minusDays(1), null);
        ask(asha, TODAY, null); // the dashboard shows a client once, for the oldest one
        paid(ask(asha, TODAY.minusDays(40), null));
        String lastMonth = ask(asha, TODAY.minusDays(40), null);
        put("/api/v1/payments/" + lastMonth + "/paid", coachJwt,
                "{\"paidOn\":\"" + TODAY.withDayOfMonth(1).minusDays(1) + "\"}").andExpect(status().isOk());

        get("/api/v1/payments", coachJwt).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.open[*].clientName", contains("Asha", "Asha", "Ravi")))
                .andExpect(jsonPath("$.data.receivedThisMonthPaise").value(250050));
        overview().andExpect(jsonPath("$.data.counts.paymentsDue").value(1))
                .andExpect(jsonPath("$.data.actionQueue[0].title").value("₹2,500.50 overdue by 1 day"));
        get("/api/v1/payments", rivalJwt).andExpect(jsonPath("$.data.open", hasSize(0)))
                .andExpect(jsonPath("$.data.receivedThisMonthPaise").value(0));
    }

    @Test
    void payments_rejectBadInputAndOtherCoaches() throws Exception {
        String url = "/api/v1/clients/" + asha.getId() + "/payments";
        post(url, coachJwt, body(TODAY, 1).replace("250050", "0")).andExpect(status().isBadRequest());
        post(url, coachJwt, body(TODAY, 13)).andExpect(status().isBadRequest());
        post(url, coachJwt, "{\"name\":\"X\",\"amountPaise\":100}").andExpect(status().isBadRequest());
        post(url, rivalJwt, body(TODAY, 1)).andExpect(status().isNotFound());
        get(url, rivalJwt).andExpect(status().isNotFound());

        String payment = ask(asha, TODAY, 1);
        put("/api/v1/payments/" + payment + "/paid", coachJwt, "{\"paidOn\":\"" + TODAY.plusDays(1) + "\"}")
                .andExpect(status().isBadRequest());
        put("/api/v1/payments/" + payment, rivalJwt, body(TODAY, 1)).andExpect(status().isNotFound());
        put("/api/v1/payments/" + payment + "/paid", rivalJwt, "{\"paidOn\":\"" + TODAY + "\"}").andExpect(status().isNotFound());
        delete("/api/v1/payments/" + payment + "/paid", rivalJwt).andExpect(status().isNotFound());
        delete("/api/v1/payments/" + payment + "/reported", rivalJwt).andExpect(status().isNotFound());
        delete("/api/v1/payments/" + payment, rivalJwt).andExpect(status().isNotFound());

        get("/api/v1/portal/payments", raviJwt).andExpect(jsonPath("$.data.payments", hasSize(0)));
        get("/api/v1/portal/payments", null).andExpect(status().isUnauthorized());
        get("/api/v1/payments", ashaJwt).andExpect(status().isForbidden());
        get("/api/v1/portal/payments", coachJwt).andExpect(status().isForbidden());
    }

    @Test
    void reminder_goesOnceADay_untilTheClientSaysTheyPaid() throws Exception {
        // Created with a far due date so that only the job can send anything, then moved.
        String payment = ask(asha, TODAY.plusDays(60), 1);
        ask(ravi, TODAY.plusDays(60), 1);

        moveAll(TODAY.plusDays(2));
        scheduler.sendPaymentReminders();
        assertThat(reminders(asha)).isZero();

        moveAll(TODAY.minusDays(3));
        jdbc.update("UPDATE clients SET status = 'INACTIVE' WHERE id = ?", ravi.getId());
        scheduler.sendPaymentReminders();
        scheduler.sendPaymentReminders();
        assertThat(reminders(asha)).isEqualTo(1);
        assertThat(reminders(ravi)).isZero();

        jdbc.update("DELETE FROM notification_logs WHERE client_id = ?", asha.getId());
        put("/api/v1/portal/payments/" + payment + "/reported", ashaJwt, null).andExpect(status().isOk());
        scheduler.sendPaymentReminders();
        assertThat(reminders(asha)).isZero();
    }

    @Test
    void rupees_useIndianGrouping() {
        assertThat(List.of(100L, 99_900L, 125_000L, 12_500_000L, 100_000_000L, 250_050L, 105L).stream()
                .map(PaymentNotifier::rupees))
                .containsExactly("₹1", "₹999", "₹1,250", "₹1,25,000", "₹10,00,000", "₹2,500.50", "₹1.05");
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private static String body(LocalDate dueOn, Integer repeatMonths) {
        return """
                {"name":"Coaching (monthly)","amountPaise":250050,"dueOn":"%s","repeatMonths":%s,"remind":true}"""
                .formatted(dueOn, repeatMonths);
    }

    private String ask(Client client, LocalDate dueOn, Integer repeatMonths) throws Exception {
        return id(post("/api/v1/clients/" + client.getId() + "/payments", coachJwt, body(dueOn, repeatMonths)));
    }

    private ResultActions paid(String payment) throws Exception {
        return put("/api/v1/payments/" + payment + "/paid", coachJwt, "{\"paidOn\":\"" + TODAY + "\"}");
    }

    private ResultActions clientPayments() throws Exception {
        return get("/api/v1/clients/" + asha.getId() + "/payments", coachJwt).andExpect(status().isOk());
    }

    private ResultActions overview() throws Exception {
        return get("/api/v1/coach/dashboard/overview", coachJwt).andExpect(status().isOk());
    }

    private void moveAll(LocalDate dueOn) {
        jdbc.update("UPDATE client_payments SET due_on = ? WHERE coach_id = ?", dueOn, coach.getId());
    }

    private int reminders(Client client) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM notification_logs WHERE type = 'PAYMENT_REMINDER' AND client_id = ?",
                Integer.class, client.getId());
    }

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
            jdbc.update("UPDATE client_payments SET previous_id = NULL WHERE coach_id = ?", c.getId());
            for (String table : List.of("notification_logs", "client_payments", "coach_packages", "clients")) {
                jdbc.update("DELETE FROM " + table + " WHERE coach_id = ?", c.getId());
            }
            coachRepository.delete(c);
        });
    }
}
