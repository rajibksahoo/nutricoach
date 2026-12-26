package com.nutricoach.coach;

import com.jayway.jsonpath.JsonPath;
import com.nutricoach.AbstractIntegrationTest;
import com.nutricoach.client.entity.Client;
import com.nutricoach.client.repository.ClientRepository;
import com.nutricoach.coach.entity.Coach;
import com.nutricoach.coach.repository.CoachRepository;
import com.nutricoach.common.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Who shows up as slipping on the dashboard, and who doesn't. */
class SlippingClientsIntegrationTest extends AbstractIntegrationTest {

    private static final LocalDate TODAY = LocalDate.now();

    @Autowired MockMvc mockMvc;
    @Autowired CoachRepository coachRepository;
    @Autowired ClientRepository clientRepository;
    @Autowired JwtService jwtService;
    @Autowired JdbcTemplate jdbc;

    private Coach coach;
    private Client asha;
    private String jwt;
    private UUID push, legs;

    @BeforeEach
    void setup() {
        cleanup("9700097001");
        cleanup("9700097002");
        coach = coach("9700097001");
        jwt = jwtService.generateToken(coach.getPhone(), coach.getId(), "ROLE_COACH");
        asha = client(coach, "9700097003", "Asha Rao");
        push = workout(coach, "Push");
        legs = workout(coach, "Legs");
        joined(asha, 30);
    }

    // ── Missed workouts ───────────────────────────────────────────────────────

    @Test
    void missedHalfOrMore_isSlipping_withSomethingToSend() throws Exception {
        for (int d : new int[]{1, 2, 3, 4}) schedule(asha, push, d);
        complete(asha, push, 4);

        Map<String, Object> row = onlyRow();
        assertThat(row).containsEntry("title", "Missed 3 of 4 workouts in the last 7 days")
                .containsEntry("detail", "Last active 4 days ago").containsEntry("priority", 4)
                .containsEntry("clientId", asha.getId().toString());
        assertThat((String) row.get("suggestedMessage")).startsWith("Hi Asha, I saw you missed 3 of your last 4 workouts.");
    }

    @Test
    void oneMissed_orFewerThanHalf_isNot() throws Exception {
        active(asha, 1);
        schedule(asha, push, 1);
        assertThat(rows()).isEmpty();

        for (int d : new int[]{2, 3, 4, 5}) schedule(asha, push, d);
        for (int d : new int[]{2, 3, 4}) complete(asha, push, d);
        assertThat(rows()).isEmpty(); // 2 of 5
    }

    @Test
    void todayAndOlderThanAWeek_areNotMissed() throws Exception {
        active(asha, 1);
        schedule(asha, push, 0);
        schedule(asha, legs, 0);
        schedule(asha, push, 8);
        schedule(asha, legs, 8);
        assertThat(rows()).isEmpty();
    }

    @Test
    void programDays_countOnceTogetherWithTheSameScheduledWorkout() throws Exception {
        active(asha, 1);
        program(asha, 5, 20, Map.of(1, push, 3, legs)); // 5 and 3 days ago
        schedule(asha, push, 5);
        assertThat(onlyRow()).containsEntry("title", "Missed all 2 workouts in the last 7 days")
                .containsEntry("detail", "Last active yesterday");
    }

    @Test
    void daysBeforeTheCoachAddedTheProgram_areNotMissed() throws Exception {
        active(asha, 1);
        program(asha, 5, 0, Map.of(1, push, 3, legs));
        assertThat(rows()).isEmpty();
    }

    @Test
    void deletedWorkoutsAndPrograms_areNotMissed() throws Exception {
        active(asha, 1);
        schedule(asha, push, 1);
        schedule(asha, push, 2);
        program(asha, 5, 20, Map.of(1, legs, 2, legs));
        jdbc.update("UPDATE workouts SET deleted_at = now() WHERE id = ?", push);
        jdbc.update("UPDATE programs SET deleted_at = now() WHERE coach_id = ?", coach.getId());
        assertThat(rows()).isEmpty();
    }

    // ── Gone quiet ────────────────────────────────────────────────────────────

    @Test
    void nothingForAWeek_isQuiet() throws Exception {
        active(asha, 6);
        assertThat(rows()).isEmpty();
        jdbc.update("DELETE FROM messages WHERE coach_id = ?", coach.getId());
        active(asha, 9);
        assertThat(onlyRow()).containsEntry("title", "Quiet for 9 days")
                .containsEntry("detail", "No workout, food, check-in or message");
    }

    @Test
    void neverActive_countsFromTheDayTheyJoined() throws Exception {
        assertThat(onlyRow()).containsEntry("title", "Quiet for 30 days")
                .containsEntry("detail", "Nothing from them since they joined");
        joined(asha, 3);
        assertThat(rows()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "INSERT INTO progress_logs (id, coach_id, client_id, logged_date) VALUES (gen_random_uuid(), ?, ?, CURRENT_DATE)",
            "INSERT INTO client_food_logs (id, coach_id, client_id, log_date, meal_type, source, name) VALUES (gen_random_uuid(), ?, ?, CURRENT_DATE, 'LUNCH', 'FOOD', 'Dal')",
            "INSERT INTO check_ins (id, coach_id, client_id, check_in_date, sent_by_client) VALUES (gen_random_uuid(), ?, ?, CURRENT_DATE, true)"})
    void anythingTheyDo_isActivity(String insert) throws Exception {
        assertThat(rows()).hasSize(1);
        jdbc.update(insert, coach.getId(), asha.getId());
        assertThat(rows()).isEmpty();
    }

    @Test
    void stepsThatArriveByThemselves_andCheckInsTheCoachWrote_areNot() throws Exception {
        jdbc.update("INSERT INTO client_health_days (id, coach_id, client_id, day, steps, created_at, updated_at) "
                + "VALUES (gen_random_uuid(), ?, ?, CURRENT_DATE, 4000, now(), now())", coach.getId(), asha.getId());
        jdbc.update("INSERT INTO check_ins (id, coach_id, client_id, check_in_date, sent_by_client) "
                + "VALUES (gen_random_uuid(), ?, ?, CURRENT_DATE, false)", coach.getId(), asha.getId());
        assertThat(rows()).hasSize(1);
    }

    // ── Who is left out ───────────────────────────────────────────────────────

    @Test
    void aMessageFromTheCoach_hidesThemForThreeDays() throws Exception {
        message(asha, "COACH", 2);
        assertThat(rows()).isEmpty();
        jdbc.update("DELETE FROM messages WHERE coach_id = ?", coach.getId());
        message(asha, "COACH", 4);
        assertThat(rows()).hasSize(1);
    }

    @Test
    void onlyActiveClients_ofThisCoach() throws Exception {
        jdbc.update("UPDATE clients SET status = 'INACTIVE' WHERE id = ?", asha.getId());
        Client theirs = client(coach("9700097002"), "9700097004", "Not Mine");
        joined(theirs, 30);
        assertThat(rows()).isEmpty();
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private List<Map<String, Object>> rows() throws Exception {
        String json = mockMvc.perform(get("/api/v1/coach/dashboard/overview").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<Map<String, Object>> rows = JsonPath.read(json, "$.data.actionQueue[?(@.type == 'SLIPPING')]");
        assertThat((Integer) JsonPath.read(json, "$.data.counts.slippingClients")).isEqualTo(rows.size());
        return rows;
    }

    private Map<String, Object> onlyRow() throws Exception {
        List<Map<String, Object>> rows = rows();
        assertThat(rows).hasSize(1);
        return rows.getFirst();
    }

    private void joined(Client c, int daysAgo) {
        jdbc.update("UPDATE clients SET created_at = now() - make_interval(days => ?) WHERE id = ?", daysAgo, c.getId());
    }

    private void active(Client c, int daysAgo) {
        message(c, "CLIENT", daysAgo);
    }

    private void message(Client c, String from, int daysAgo) {
        jdbc.update("INSERT INTO messages (id, coach_id, client_id, sender_type, content, read_at, created_at) "
                + "VALUES (gen_random_uuid(), ?, ?, ?, 'Hi', now(), now() - make_interval(days => ?))", coach.getId(), c.getId(), from, daysAgo);
    }

    private void schedule(Client c, UUID workout, int daysAgo) {
        jdbc.update("INSERT INTO client_workout_schedules (id, coach_id, client_id, workout_id, scheduled_date, created_at) "
                + "VALUES (gen_random_uuid(), ?, ?, ?, ?, now() - interval '20 days')", coach.getId(), c.getId(), workout, TODAY.minusDays(daysAgo));
    }

    private void complete(Client c, UUID workout, int daysAgo) {
        jdbc.update("INSERT INTO client_workout_completions (id, coach_id, client_id, workout_id, workout_date, completed_at) "
                        + "VALUES (gen_random_uuid(), ?, ?, ?, ?, now() - make_interval(days => ?))",
                coach.getId(), c.getId(), workout, TODAY.minusDays(daysAgo), daysAgo);
    }

    private void program(Client c, int startedDaysAgo, int assignedDaysAgo, Map<Integer, UUID> days) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO programs (id, coach_id, name, duration_days) VALUES (?, ?, 'Block', 28)", id, coach.getId());
        days.forEach((day, workout) -> jdbc.update(
                "INSERT INTO program_days (id, program_id, day_number, workout_id) VALUES (gen_random_uuid(), ?, ?, ?)", id, day, workout));
        jdbc.update("INSERT INTO client_program_assignments (id, coach_id, client_id, program_id, start_date, assigned_at) "
                        + "VALUES (gen_random_uuid(), ?, ?, ?, ?, now() - make_interval(days => ?))",
                coach.getId(), c.getId(), id, TODAY.minusDays(startedDaysAgo), assignedDaysAgo);
    }

    private UUID workout(Coach coach, String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO workouts (id, coach_id, name) VALUES (?, ?, ?)", id, coach.getId(), name);
        return id;
    }

    private Coach coach(String phone) {
        return coachRepository.save(Coach.builder().phone(phone).name("Coach " + phone)
                .trialEndsAt(Instant.now().plusSeconds(86400)).build());
    }

    private Client client(Coach coach, String phone, String name) {
        return clientRepository.save(Client.builder().coachId(coach.getId()).phone(phone).name(name)
                .status(Client.Status.ACTIVE).build());
    }

    private void cleanup(String phone) {
        coachRepository.findByPhone(phone).ifPresent(c -> {
            jdbc.update("DELETE FROM program_days WHERE program_id IN (SELECT id FROM programs WHERE coach_id = ?)", c.getId());
            for (String table : List.of("messages", "check_ins", "progress_logs", "client_food_logs", "client_health_days",
                    "client_workout_completions", "client_workout_schedules", "client_program_assignments", "programs", "workouts", "clients")) {
                jdbc.update("DELETE FROM " + table + " WHERE coach_id = ?", c.getId());
            }
            coachRepository.delete(c);
        });
    }
}
