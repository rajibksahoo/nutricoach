package com.nutricoach.library;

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
import java.util.UUID;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Weights worked out for each client: a percent of their max, or a little more each time. */
class StrengthTargetIntegrationTest extends AbstractIntegrationTest {

    private static final LocalDate TODAY = LocalDate.now();

    @Autowired MockMvc mockMvc;
    @Autowired CoachRepository coachRepository;
    @Autowired ClientRepository clientRepository;
    @Autowired JwtService jwtService;
    @Autowired JdbcTemplate jdbc;

    private Coach coach;
    private Client asha, ravi;
    private String coachJwt, rivalJwt, ashaJwt, raviJwt, exercise, section, line, workout;

    @BeforeEach
    void setup() throws Exception {
        cleanup("9700097001");
        cleanup("9700097002");
        coach = coach("9700097001");
        Coach rival = coach("9700097002");
        coachJwt = jwtService.generateToken(coach.getPhone(), coach.getId(), "ROLE_COACH");
        rivalJwt = jwtService.generateToken(rival.getPhone(), rival.getId(), "ROLE_COACH");
        asha = client("9700097003", "Asha");
        ravi = client("9700097004", "Ravi");
        ashaJwt = jwtService.generateClientToken(asha.getPhone(), asha.getId(), coach.getId());
        raviJwt = jwtService.generateClientToken(ravi.getPhone(), ravi.getId(), coach.getId());

        exercise = id(call(HttpMethod.POST, "/api/v1/library/exercises", coachJwt, "{\"name\":\"Test Squat\",\"category\":\"strength\"}"));
        workout = id(call(HttpMethod.POST, "/api/v1/library/workouts", coachJwt, "{\"name\":\"Legs\"}"));
        section = id(call(HttpMethod.POST, "/api/v1/library/workout-sections", coachJwt, "{\"name\":\"Main\",\"sectionType\":\"MAIN\"}"));
        call(HttpMethod.POST, "/api/v1/library/workouts/" + workout + "/sections", coachJwt, "{\"sectionId\":\"" + section + "\"}")
                .andExpect(status().is2xxSuccessful());
        line = JsonPath.read(call(HttpMethod.POST, "/api/v1/library/workout-sections/" + section + "/exercises", coachJwt,
                "{\"exerciseId\":\"" + exercise + "\",\"sets\":2,\"reps\":5,\"percentOfMax\":75}").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.data.exercises[0].id");
        for (Client c : new Client[]{asha, ravi}) for (int days : new int[]{3, 0}) {
            jdbc.update("INSERT INTO client_workout_schedules (id, coach_id, client_id, workout_id, scheduled_date, created_at, updated_at) "
                    + "VALUES (gen_random_uuid(), ?, ?, ?::uuid, ?, now(), now())", coach.getId(), c.getId(), workout, TODAY.minusDays(days));
        }
    }

    @Test
    void percent_givesEachClientTheirOwnWeight() throws Exception {
        session(ashaJwt).andExpect(jsonPath("$.data.sections[0].exercises[0].target").value("75% of max x 5"))
                .andExpect(jsonPath("$.data.sections[0].exercises[0].weight").doesNotExist())
                .andExpect(jsonPath("$.data.sections[0].exercises[0].percentOfMax").value(75))
                .andExpect(jsonPath("$.data.sections[0].exercises[0].weightNote").value(startsWith("75% of your max. Enter")));

        max(ashaJwt, "100").andExpect(status().isOk()).andExpect(jsonPath("$.data.estimated").value(false));
        finish(raviJwt, TODAY.minusDays(3), "60", 5, 5); // estimated max 70
        session(ashaJwt).andExpect(jsonPath("$.data.sections[0].exercises[0].weight").value("75kg"))
                .andExpect(jsonPath("$.data.sections[0].exercises[0].target").value("75kg x 5"))
                .andExpect(jsonPath("$.data.sections[0].exercises[0].weightNote").value("75% of your max, 100 kg"));
        session(raviJwt).andExpect(jsonPath("$.data.sections[0].exercises[0].weight").value("52.5kg"));

        // What they do today does not move today's target.
        finish(raviJwt, TODAY, "90", 5, 5);
        session(raviJwt).andExpect(jsonPath("$.data.sections[0].exercises[0].weight").value("52.5kg"));
    }

    @Test
    void increase_goesUpAfterAFullWorkout() throws Exception {
        patch("{\"weight\":\"60kg\",\"increaseKg\":2.5}").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.exercises[0].percentOfMax").doesNotExist())
                .andExpect(jsonPath("$.data.exercises[0].increaseKg").value(2.5));
        session(ashaJwt).andExpect(jsonPath("$.data.sections[0].exercises[0].weight").value("60kg"));
        finish(ashaJwt, TODAY.minusDays(3), "60", 5, 5);
        finish(raviJwt, TODAY.minusDays(3), "60", 5, 4);
        session(ashaJwt).andExpect(jsonPath("$.data.sections[0].exercises[0].target").value("62.5kg x 5"))
                .andExpect(jsonPath("$.data.sections[0].exercises[0].weightNote").value(startsWith("2.5 kg more")));
        session(raviJwt).andExpect(jsonPath("$.data.sections[0].exercises[0].weight").value("60kg"));
    }

    @Test
    void theTwoRules_neverHoldTogether() throws Exception {
        patch("{\"percentOfMax\":80,\"increaseKg\":2.5}").andExpect(status().isBadRequest());
        patch("{\"percentOfMax\":80,\"weight\":\"60kg\"}").andExpect(status().isBadRequest());
        patch("{\"percentOfMax\":121}").andExpect(status().isBadRequest());
        patch("{\"weight\":\"60kg\"}").andExpect(jsonPath("$.data.exercises[0].percentOfMax").doesNotExist());
        patch("{\"increaseKg\":5}").andExpect(jsonPath("$.data.exercises[0].weight").value("60kg"));
        patch("{\"percentOfMax\":80}").andExpect(jsonPath("$.data.exercises[0].weight").doesNotExist())
                .andExpect(jsonPath("$.data.exercises[0].increaseKg").doesNotExist());
        patch("{\"percentOfMax\":0}").andExpect(jsonPath("$.data.exercises[0].percentOfMax").doesNotExist());
        call(HttpMethod.POST, "/api/v1/library/workout-sections/" + section + "/exercises", coachJwt,
                "{\"exerciseId\":\"" + exercise + "\",\"percentOfMax\":80,\"increaseKg\":2.5}").andExpect(status().isBadRequest());
    }

    @Test
    void copies_keepTheRule() throws Exception {
        call(HttpMethod.POST, "/api/v1/library/workouts/" + workout + "/duplicate", coachJwt, null)
                .andExpect(jsonPath("$.data.sections[0].exercises[0].percentOfMax").value(75));
    }

    @Test
    void coach_managesMaxes_onlyForTheirOwnClients() throws Exception {
        String url = "/api/v1/library/clients/" + asha.getId() + "/exercise-maxes", one = url + "/" + exercise;
        finish(ashaJwt, TODAY.minusDays(3), "60", 5, 5);
        call(HttpMethod.GET, url, coachJwt, null).andExpect(status().isOk()).andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].exerciseName").value("Test Squat"))
                .andExpect(jsonPath("$.data[0].weightKg").value(70)).andExpect(jsonPath("$.data[0].estimated").value(true));
        call(HttpMethod.PUT, one, coachJwt, "{\"weightKg\":65}").andExpect(status().isOk());
        call(HttpMethod.PUT, one, coachJwt, "{\"weightKg\":66}").andExpect(status().isOk());
        call(HttpMethod.GET, url, coachJwt, null).andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].weightKg").value(66)).andExpect(jsonPath("$.data[0].estimated").value(false));
        call(HttpMethod.DELETE, one, coachJwt, null).andExpect(status().isOk());
        call(HttpMethod.DELETE, one, coachJwt, null).andExpect(status().isNotFound());
        call(HttpMethod.GET, url, coachJwt, null).andExpect(jsonPath("$.data[0].weightKg").value(70));

        call(HttpMethod.PUT, one, coachJwt, "{\"weightKg\":0}").andExpect(status().isBadRequest());
        call(HttpMethod.PUT, url + "/" + UUID.randomUUID(), coachJwt, "{\"weightKg\":60}").andExpect(status().isNotFound());
        call(HttpMethod.PUT, one, rivalJwt, "{\"weightKg\":60}").andExpect(status().isNotFound());
        call(HttpMethod.GET, url, rivalJwt, null).andExpect(status().isNotFound());
        call(HttpMethod.DELETE, one, rivalJwt, null).andExpect(status().isNotFound());
        call(HttpMethod.GET, url, ashaJwt, null).andExpect(status().isForbidden());
        call(HttpMethod.GET, url, null, null).andExpect(status().isUnauthorized());
        max(coachJwt, "60").andExpect(status().isForbidden());
    }

    // ── Ratings, streaks and badges ───────────────────────────────────────────

    @Test
    void rating_canBeSentWithTheWorkoutOrAfterIt_andReachesTheCoach() throws Exception {
        String url = "/api/v1/portal/workouts/complete", log = "/api/v1/library/clients/" + asha.getId() + "/workout-log";
        String start = "{\"workoutId\":\"" + workout + "\",\"date\":\"" + TODAY + "\"";
        finish(ashaJwt, TODAY, "60", 5, 5);
        call(HttpMethod.POST, url, ashaJwt, start + ",\"rating\":4,\"note\":\" Knee felt fine \"}").andExpect(status().isCreated());
        call(HttpMethod.GET, log, coachJwt, null).andExpect(jsonPath("$.data[0].rating").value(4))
                .andExpect(jsonPath("$.data[0].clientNote").value("Knee felt fine"))
                .andExpect(jsonPath("$.data[0].exercises[0].sets", hasSize(2))); // the sets are left alone
        finish(ashaJwt, TODAY, "60", 5, 4); // and so is the rating when the sets are corrected
        session(ashaJwt).andExpect(jsonPath("$.data.rating").value(4)).andExpect(jsonPath("$.data.clientNote").value("Knee felt fine"));
        call(HttpMethod.POST, url, ashaJwt, start + ",\"note\":\"\"}").andExpect(status().isCreated());
        session(ashaJwt).andExpect(jsonPath("$.data.clientNote").doesNotExist()).andExpect(jsonPath("$.data.rating").value(4));
        call(HttpMethod.POST, url, ashaJwt, start + ",\"rating\":6}").andExpect(status().isBadRequest());
    }

    @Test
    void badges_followWhatWasLogged() throws Exception {
        String portal = "/api/v1/portal/achievements", forCoach = "/api/v1/clients/" + asha.getId() + "/achievements";
        call(HttpMethod.GET, portal, ashaJwt, null).andExpect(status().isOk()).andExpect(jsonPath("$.data.weekStreak").value(0))
                .andExpect(jsonPath("$.data.badges[?(@.earnedOn)]", hasSize(0)));
        finish(ashaJwt, TODAY.minusDays(3), "60", 5, 5);
        call(HttpMethod.GET, portal, ashaJwt, null).andExpect(jsonPath("$.data.badges[?(@.earnedOn)].key", contains("WORKOUTS_1")));
        finish(ashaJwt, TODAY, "62.5", 5, 5);
        jdbc.update("INSERT INTO client_food_logs (id, coach_id, client_id, log_date, meal_type, source, name, calories, created_at, updated_at) "
                + "SELECT gen_random_uuid(), ?, ?, current_date - g, 'SNACK', 'CUSTOM', 'Apple', 50, now(), now() FROM generate_series(1, 7) g",
                coach.getId(), asha.getId());
        call(HttpMethod.GET, forCoach, coachJwt, null).andExpect(status().isOk()).andExpect(jsonPath("$.data.workouts").value(2))
                .andExpect(jsonPath("$.data.weekStreak").value(greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.data.badges[?(@.earnedOn)].key", contains("WORKOUTS_1", "FIRST_RECORD", "FOOD_7")))
                .andExpect(jsonPath("$.data.badges[?(@.key == 'WORKOUTS_10')].progress", contains(2)));
        call(HttpMethod.GET, forCoach, rivalJwt, null).andExpect(status().isNotFound());
        call(HttpMethod.GET, forCoach, ashaJwt, null).andExpect(status().isForbidden());
        call(HttpMethod.GET, portal, coachJwt, null).andExpect(status().isForbidden());
        call(HttpMethod.GET, portal, null, null).andExpect(status().isUnauthorized());
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private ResultActions session(String jwt) throws Exception {
        return call(HttpMethod.GET, "/api/v1/portal/workouts/" + workout + "/session?date=" + TODAY, jwt, null).andExpect(status().isOk());
    }

    private ResultActions max(String jwt, String kg) throws Exception {
        return call(HttpMethod.PUT, "/api/v1/portal/workouts/exercises/" + exercise + "/max", jwt, "{\"weightKg\":" + kg + "}");
    }

    private ResultActions patch(String body) throws Exception {
        return call(HttpMethod.PATCH, "/api/v1/library/workout-sections/" + section + "/exercises/" + line, coachJwt, body);
    }

    private void finish(String jwt, LocalDate date, String kg, int... reps) throws Exception {
        StringBuilder sets = new StringBuilder();
        for (int i = 0; i < reps.length; i++) {
            sets.append(i == 0 ? "" : ",").append("{\"sectionExerciseId\":\"" + line + "\",\"exerciseId\":\"" + exercise
                    + "\",\"setNumber\":" + (i + 1) + ",\"weightKg\":" + kg + ",\"reps\":" + reps[i] + "}");
        }
        call(HttpMethod.POST, "/api/v1/portal/workouts/complete", jwt,
                "{\"workoutId\":\"" + workout + "\",\"date\":\"" + date + "\",\"sets\":[" + sets + "]}").andExpect(status().isCreated());
    }

    private static String id(ResultActions result) throws Exception {
        return JsonPath.read(result.andExpect(status().is2xxSuccessful()).andReturn().getResponse().getContentAsString(), "$.data.id");
    }

    private ResultActions call(HttpMethod method, String url, String jwt, String body) throws Exception {
        var req = request(method, url);
        if (jwt != null) req.header("Authorization", "Bearer " + jwt);
        if (body != null) req.contentType(MediaType.APPLICATION_JSON).content(body);
        return mockMvc.perform(req);
    }

    private Coach coach(String phone) {
        return coachRepository.save(Coach.builder().phone(phone).name("Strength Coach")
                .trialEndsAt(Instant.now().plusSeconds(14 * 24 * 3600L)).build());
    }

    private Client client(String phone, String name) {
        return clientRepository.save(Client.builder().coachId(coach.getId()).phone(phone).name(name).status(Client.Status.ACTIVE).build());
    }

    private void cleanup(String phone) {
        coachRepository.findByPhone(phone).ifPresent(c -> {
            for (String sql : new String[]{
                    "DELETE FROM client_exercise_maxes WHERE coach_id = ?", "DELETE FROM client_food_logs WHERE coach_id = ?",
                    "DELETE FROM client_workout_sets WHERE coach_id = ?",
                    "DELETE FROM client_workout_completions WHERE coach_id = ?", "DELETE FROM client_workout_schedules WHERE coach_id = ?",
                    "DELETE FROM workout_section_assignments WHERE workout_id IN (SELECT id FROM workouts WHERE coach_id = ?)",
                    "DELETE FROM workout_section_exercises WHERE section_id IN (SELECT id FROM workout_sections WHERE coach_id = ?)",
                    "DELETE FROM workout_sections WHERE coach_id = ?", "DELETE FROM workouts WHERE coach_id = ?",
                    "DELETE FROM exercises WHERE coach_id = ?", "DELETE FROM notification_logs WHERE coach_id = ?",
                    "DELETE FROM clients WHERE coach_id = ?"}) jdbc.update(sql, c.getId());
            coachRepository.delete(c);
        });
    }
}
