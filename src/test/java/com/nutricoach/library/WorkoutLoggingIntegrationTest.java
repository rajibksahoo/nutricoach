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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** The whole workout loop: build it, do it, log it, look back at it, and change it for one client. */
class WorkoutLoggingIntegrationTest extends AbstractIntegrationTest {

    private static final LocalDate TODAY = LocalDate.now();

    @Autowired MockMvc mockMvc;
    @Autowired CoachRepository coachRepository;
    @Autowired ClientRepository clientRepository;
    @Autowired JwtService jwtService;
    @Autowired JdbcTemplate jdbc;

    private Client client;
    private String coachJwt, rivalJwt, clientJwt;
    private String squat, plank, workoutId, sectionId, squatLine, plankLine;

    @BeforeEach
    void setup() throws Exception {
        cleanup("9700060001");
        cleanup("9700060002");
        Coach coach = coach("9700060001");
        Coach rival = coach("9700060002");
        coachJwt = jwtService.generateToken(coach.getPhone(), coach.getId(), "ROLE_COACH");
        rivalJwt = jwtService.generateToken(rival.getPhone(), rival.getId(), "ROLE_COACH");
        client = client(coach, "9700060003");
        clientJwt = jwt(client);

        squat = id(coachPost("/api/v1/library/exercises", """
                {"name":"My Squat","description":"Sit down between your hips","videoUrl":"https://youtu.be/8PMjqgR8Wa8"}"""));
        plank = id(coachPost("/api/v1/library/exercises", "{\"name\":\"My Plank\"}"));
        workoutId = id(coachPost("/api/v1/library/workouts", "{\"name\":\"Leg Day\"}"));
        sectionId = id(coachPost("/api/v1/library/workout-sections", "{\"name\":\"Main\",\"sectionType\":\"MAIN\"}"));
        coachPost("/api/v1/library/workouts/" + workoutId + "/sections", "{\"sectionId\":\"" + sectionId + "\",\"position\":0}");
        squatLine = line(sectionId, "{\"exerciseId\":\"" + squat
                + "\",\"position\":0,\"sets\":3,\"reps\":10,\"weight\":\"60kg\",\"restSeconds\":90,\"tempo\":\"3-1-1-0\",\"rpe\":8}");
        plankLine = line(sectionId, "{\"exerciseId\":\"" + plank + "\",\"position\":1,\"sets\":2,\"durationSeconds\":30}");
    }

    // ── Set logging ───────────────────────────────────────────────────────────

    @Test
    void session_hasEverythingNeededToDoTheWorkout() throws Exception {
        schedule(workoutId, TODAY);

        session(workoutId, TODAY).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.workoutName").value("Leg Day"))
                .andExpect(jsonPath("$.data.completed").value(false))
                .andExpect(jsonPath("$.data.sections[0].formatLabel").doesNotExist())
                .andExpect(jsonPath("$.data.sections[0].exercises[0].name").value("My Squat"))
                .andExpect(jsonPath("$.data.sections[0].exercises[0].videoUrl").value("https://youtu.be/8PMjqgR8Wa8"))
                .andExpect(jsonPath("$.data.sections[0].exercises[0].instructions").value("Sit down between your hips"))
                .andExpect(jsonPath("$.data.sections[0].exercises[0].target").value("60kg x 10"))
                .andExpect(jsonPath("$.data.sections[0].exercises[0].setCount").value(3))
                .andExpect(jsonPath("$.data.sections[0].exercises[0].restSeconds").value(90))
                .andExpect(jsonPath("$.data.sections[0].exercises[0].tempo").value("3-1-1-0"))
                .andExpect(jsonPath("$.data.sections[0].exercises[0].rpe").value(8.0))
                .andExpect(jsonPath("$.data.sections[0].exercises[0].lastSets.length()").value(0))
                .andExpect(jsonPath("$.data.sections[0].exercises[1].target").value("30s"));
    }

    @Test
    void complete_savesSets_andSendingAgainReplacesThem() throws Exception {
        schedule(workoutId, TODAY);

        complete(TODAY, set(squatLine, squat, 1, 10, 60) + "," + set(squatLine, squat, 2, 9, 60))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.completed").value(true))
                .andExpect(jsonPath("$.data.newPersonalBests.length()").value(0));
        complete(TODAY, set(squatLine, squat, 1, 8, 65)).andExpect(status().isCreated());

        session(workoutId, TODAY)
                .andExpect(jsonPath("$.data.completed").value(true))
                .andExpect(jsonPath("$.data.sections[0].exercises[0].logged.length()").value(1))
                .andExpect(jsonPath("$.data.sections[0].exercises[0].logged[0].reps").value(8))
                .andExpect(jsonPath("$.data.sections[0].exercises[0].logged[0].weightKg").value(65.0));
        // "Mark done" sends no sets and must not wipe the log.
        clientPost("/api/v1/portal/workouts/complete", "{\"workoutId\":\"" + workoutId + "\",\"date\":\"" + TODAY + "\"}")
                .andExpect(status().isCreated());
        session(workoutId, TODAY).andExpect(jsonPath("$.data.sections[0].exercises[0].logged.length()").value(1));
    }

    @Test
    void complete_keepsWhatWasDone_whenTheCoachRemovedTheExerciseMeanwhile() throws Exception {
        schedule(workoutId, TODAY);
        mockMvc.perform(auth(delete("/api/v1/library/workout-sections/{s}/exercises/{e}", sectionId, plankLine), coachJwt))
                .andExpect(status().is2xxSuccessful());

        complete(TODAY, set(squatLine, squat, 1, 10, 60) + "," + set(plankLine, plank, 1, 0, 0))
                .andExpect(status().isCreated());

        coachGet("/api/v1/library/clients/" + client.getId() + "/workout-log")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].exercises.length()").value(2))
                .andExpect(jsonPath("$.data[0].exercises[0].plannedSets").value(3))
                .andExpect(jsonPath("$.data[0].exercises[0].target").value("60kg x 10"))
                .andExpect(jsonPath("$.data[0].exercises[1].name").value("My Plank"))
                .andExpect(jsonPath("$.data[0].exercises[1].plannedSets").doesNotExist());
    }

    @Test
    void complete_rejectsBadSets() throws Exception {
        schedule(workoutId, TODAY);
        complete(TODAY, set(squatLine, squat, 0, 10, 60)).andExpect(status().isBadRequest());
        complete(TODAY, set(squatLine, squat, 1, -1, 60)).andExpect(status().isBadRequest());
        complete(TODAY, set(squatLine, squat, 1, 10, 5000)).andExpect(status().isBadRequest());
        complete(TODAY, set(squatLine, squat, 1, 10, 60) + "," + set(squatLine, squat, 1, 10, 60))
                .andExpect(status().isBadRequest());

        // A line that is not in the workout must name an exercise this coach can use.
        String rivals = id(as(rivalJwt, post("/api/v1/library/exercises"), "{\"name\":\"Rival Move\"}"));
        complete(TODAY, set(UUID.randomUUID().toString(), rivals, 1, 10, 60)).andExpect(status().isBadRequest());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM client_workout_completions WHERE client_id = ?",
                Integer.class, client.getId())).isZero();
    }

    @Test
    void session_isOnlyForWorkoutsTheClientWasGiven() throws Exception {
        session(workoutId, TODAY).andExpect(status().isNotFound());
        schedule(workoutId, TODAY);
        session(workoutId, TODAY.plusDays(1)).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/portal/workouts/{id}/session", workoutId).param("date", TODAY.toString()))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(auth(get("/api/v1/portal/workouts/{id}/session", workoutId).param("date", TODAY.toString()), coachJwt))
                .andExpect(status().isForbidden());
        mockMvc.perform(auth(get("/api/v1/portal/workouts/{id}/session", workoutId), clientJwt))
                .andExpect(status().isBadRequest());
    }

    // ── History and personal bests ────────────────────────────────────────────

    @Test
    void history_showsLastTime_andBests() throws Exception {
        schedule(workoutId, TODAY.minusDays(3));
        schedule(workoutId, TODAY);
        complete(TODAY.minusDays(3), set(squatLine, squat, 1, 10, 60) + "," + set(squatLine, squat, 2, 6, 70))
                .andExpect(jsonPath("$.data.newPersonalBests.length()").value(0));

        session(workoutId, TODAY)
                .andExpect(jsonPath("$.data.sections[0].exercises[0].lastDate").value(TODAY.minusDays(3).toString()))
                .andExpect(jsonPath("$.data.sections[0].exercises[0].lastSets.length()").value(2));

        // Same weight for more reps is a new best.
        complete(TODAY, set(squatLine, squat, 1, 8, 70)).andExpect(jsonPath("$.data.newPersonalBests[0]").value("My Squat"));

        for (String url : List.of("/api/v1/portal/workouts/exercises/" + squat + "/history",
                "/api/v1/library/clients/" + client.getId() + "/exercises/" + squat + "/history")) {
            mockMvc.perform(auth(get(url), url.contains("portal") ? clientJwt : coachJwt)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.exerciseName").value("My Squat"))
                    .andExpect(jsonPath("$.data.days[0].date").value(TODAY.toString()))
                    .andExpect(jsonPath("$.data.days[1].sets.length()").value(2))
                    .andExpect(jsonPath("$.data.best.weightKg").value(70.0))
                    .andExpect(jsonPath("$.data.best.reps").value(8));
        }
        mockMvc.perform(auth(get("/api/v1/portal/workouts/personal-bests"), clientJwt))
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].date").value(TODAY.toString()));
    }

    @Test
    void history_isClosedToOtherCoachesAndClients() throws Exception {
        schedule(workoutId, TODAY);
        complete(TODAY, set(squatLine, squat, 1, 10, 60));
        String base = "/api/v1/library/clients/" + client.getId();
        for (String path : List.of("/workout-log", "/personal-bests", "/exercises/" + squat + "/history")) {
            mockMvc.perform(auth(get(base + path), rivalJwt)).andExpect(status().isNotFound());
            mockMvc.perform(auth(get(base + path), clientJwt)).andExpect(status().isForbidden());
            mockMvc.perform(get(base + path)).andExpect(status().isUnauthorized());
        }
        Client other = client(coachRepository.findByPhone("9700060001").orElseThrow(), "9700060004");
        mockMvc.perform(auth(get("/api/v1/portal/workouts/personal-bests"), jwt(other)))
                .andExpect(jsonPath("$.data.length()").value(0));
        mockMvc.perform(auth(get("/api/v1/portal/workouts/exercises/{id}/history", squat), jwt(other)))
                .andExpect(jsonPath("$.data.days.length()").value(0));
    }

    // ── Missed workouts ───────────────────────────────────────────────────────

    @Test
    void missed_listsTheLastWeek_andCanStillBeDone() throws Exception {
        schedule(workoutId, TODAY.minusDays(8));
        schedule(workoutId, TODAY.minusDays(7));
        schedule(workoutId, TODAY.minusDays(1));
        schedule(workoutId, TODAY);

        mockMvc.perform(auth(get("/api/v1/portal/workouts/missed"), clientJwt)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].date").value(
                        contains(TODAY.minusDays(1).toString(), TODAY.minusDays(7).toString())));

        complete(TODAY.minusDays(1), "").andExpect(status().isCreated());
        complete(TODAY.minusDays(8), "").andExpect(status().isNotFound());
        mockMvc.perform(auth(get("/api/v1/portal/workouts/missed"), clientJwt))
                .andExpect(jsonPath("$.data.length()").value(1));
        mockMvc.perform(get("/api/v1/portal/workouts/missed")).andExpect(status().isUnauthorized());
    }

    @Test
    void anytime_finishedOffline_canArriveDaysLater() throws Exception {
        coachPost("/api/v1/library/workouts/" + workoutId + "/assignments", "{\"clientIds\":[\"" + client.getId() + "\"]}")
                .andExpect(status().is2xxSuccessful());
        complete(TODAY.minusDays(7), set(squatLine, squat, 1, 10, 60)).andExpect(status().isCreated());
        complete(TODAY.minusDays(8), "").andExpect(status().isNotFound());
        complete(TODAY.plusDays(1), "").andExpect(status().isNotFound());
    }

    // ── Swapping an exercise ──────────────────────────────────────────────────

    @Test
    void swaps_offerTheSameMuscleAndMovement_butNothingWithoutThem() throws Exception {
        String backSquat = builtIn("Back squat");
        String line = line(sectionId, "{\"exerciseId\":\"" + backSquat + "\",\"position\":2,\"reps\":5,\"weight\":\"100kg\"}");
        schedule(workoutId, TODAY);

        String body = session(workoutId, TODAY).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sections[0].exercises[0].swaps.length()").value(0))
                .andReturn().getResponse().getContentAsString();
        String swaps = "$.data.sections[0].exercises[?(@.sectionExerciseId == '" + line + "')].swaps[*]";
        assertThat(JsonPath.<List<String>>read(body, swaps + ".name"))
                .hasSize(12).contains("Leg press", "Goblet squat", "Front squat").doesNotContain("Back squat", "Jump squat");
        assertThat(JsonPath.<List<String>>read(body, swaps + ".equipment").subList(0, 3)).doesNotContain("Barbell").doesNotHaveDuplicates();
        assertThat(JsonPath.<List<String>>read(body, swaps + ".target")).containsOnly("5 reps");
        assertThat(JsonPath.<List<String>>read(body, swaps + ".videoUrl")).hasSize(12).doesNotContainNull();
    }

    @Test
    void swap_isLoggedUnderWhatWasDone_andTheCoachSeesIt() throws Exception {
        String legPress = builtIn("Leg press");
        String plankSwap = builtIn("Crunch");
        schedule(workoutId, TODAY.minusDays(1));
        schedule(workoutId, TODAY);

        // Squat changed after the first set, plank before it.
        complete(TODAY.minusDays(1), set(squatLine, squat, 1, 10, 60) + "," + set(squatLine, legPress, 2, 12, 120) + ","
                + set(plankLine, plankSwap, 1, 15, 0)).andExpect(status().isCreated());

        session(workoutId, TODAY.minusDays(1))
                .andExpect(jsonPath("$.data.sections[0].exercises[0].logged[*].exerciseId").value(contains(squat, legPress)))
                .andExpect(jsonPath("$.data.sections[0].exercises[0].swaps[0].name").value("Leg press"));
        mockMvc.perform(auth(get("/api/v1/portal/workouts/personal-bests"), clientJwt))
                .andExpect(jsonPath("$.data[?(@.exerciseId == '" + squat + "')].weightKg").value(60.0))
                .andExpect(jsonPath("$.data[?(@.exerciseId == '" + legPress + "')].weightKg").value(120.0));
        coachGet("/api/v1/library/clients/" + client.getId() + "/workout-log")
                .andExpect(jsonPath("$.data[0].exercises[*].name").value(contains("My Squat", "Leg press", "Crunch")))
                .andExpect(jsonPath("$.data[0].exercises[0].insteadOf").doesNotExist())
                .andExpect(jsonPath("$.data[0].exercises[1].insteadOf").value("My Squat"))
                .andExpect(jsonPath("$.data[0].exercises[1].target").value("10 reps"))
                .andExpect(jsonPath("$.data[0].exercises[1].plannedSets").doesNotExist())
                .andExpect(jsonPath("$.data[0].exercises[2].insteadOf").value("My Plank"))
                .andExpect(jsonPath("$.data[0].exercises[2].plannedSets").value(2));
    }

    @Test
    void swap_acceptsAnExerciseDeletedSince_butNeverAnotherCoachs() throws Exception {
        schedule(workoutId, TODAY);
        String rivals = id(as(rivalJwt, post("/api/v1/library/exercises"), "{\"name\":\"Rival Move\"}"));
        complete(TODAY, set(squatLine, rivals, 1, 10, 60)).andExpect(status().isBadRequest());

        String gone = id(coachPost("/api/v1/library/exercises", "{\"name\":\"Old Move\"}"));
        mockMvc.perform(auth(delete("/api/v1/library/exercises/{id}", gone), coachJwt)).andExpect(status().is2xxSuccessful());
        complete(TODAY, set(squatLine, gone, 1, 10, 60)).andExpect(status().isCreated());
        session(workoutId, TODAY).andExpect(jsonPath("$.data.sections[0].exercises[0].swaps[0].name").value("Old Move"));
    }

    // ── Built-in exercises ────────────────────────────────────────────────────

    @Test
    void builtInExercises_areThereForANewCoach_butCannotBeChanged() throws Exception {
        String body = mockMvc.perform(auth(get("/api/v1/library/exercises"), rivalJwt)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<String> ids = JsonPath.read(body, "$.data[?(@.builtIn == true)].id");
        assertThat(ids).hasSizeGreaterThan(150);
        List<String> withoutText = JsonPath.read(body, "$.data[?(@.builtIn == true && @.description == null)].id");
        assertThat(withoutText).isEmpty();
        List<String> videos = JsonPath.read(body, "$.data[?(@.builtIn == true)].videoUrl");
        assertThat(videos).hasSameSizeAs(ids)
                .allSatisfy(url -> assertThat(url).matches("https://www\\.youtube\\.com/watch\\?v=[\\w-]{11}"));
        String builtIn = ids.getFirst();

        mockMvc.perform(auth(get("/api/v1/library/exercises/{id}", builtIn), coachJwt)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.custom").value(false));
        as(coachJwt, put("/api/v1/library/exercises/{id}", builtIn), "{\"name\":\"Mine now\"}").andExpect(status().isNotFound());
        mockMvc.perform(auth(delete("/api/v1/library/exercises/{id}", builtIn), coachJwt)).andExpect(status().isNotFound());
        assertThat(line(sectionId, "{\"exerciseId\":\"" + builtIn + "\"}")).isNotBlank();
        as(coachJwt, post("/api/v1/library/workout-sections/{id}/exercises", sectionId), "{\"exerciseId\":\""
                + id(as(rivalJwt, post("/api/v1/library/exercises"), "{\"name\":\"Rival Move\"}")) + "\"}")
                .andExpect(status().isNotFound());
    }

    @Test
    void templates_useBuiltInExercises_andCreateNone() throws Exception {
        String templates = mockMvc.perform(auth(get("/api/v1/library/workout-templates"), rivalJwt))
                .andReturn().getResponse().getContentAsString();
        for (String template : JsonPath.<List<String>>read(templates, "$.data[*].id")) {
            as(rivalJwt, post("/api/v1/library/workout-templates/{id}/instantiate", template), "{}")
                    .andExpect(status().is2xxSuccessful());
        }
        mockMvc.perform(auth(get("/api/v1/library/exercises"), rivalJwt))
                .andExpect(jsonPath("$.data[?(@.builtIn == false)]").isEmpty());
    }

    // ── Block formats ─────────────────────────────────────────────────────────

    @Test
    void blockFormat_setsRoundsForEveryExercise() throws Exception {
        schedule(workoutId, TODAY);
        as(coachJwt, put("/api/v1/library/workout-sections/{id}", sectionId),
                "{\"format\":\"SUPERSET\",\"rounds\":4}").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.format").value("SUPERSET"));
        session(workoutId, TODAY)
                .andExpect(jsonPath("$.data.sections[0].formatLabel").value("Superset · 4 rounds"))
                .andExpect(jsonPath("$.data.sections[0].exercises[*].setCount").value(contains(4, 4)));
        mockMvc.perform(auth(get("/api/v1/portal/workouts"), clientJwt))
                .andExpect(jsonPath("$.data[0].exercises[*].sets").value(contains(4, 4)));

        as(coachJwt, put("/api/v1/library/workout-sections/{id}", sectionId),
                "{\"format\":\"AMRAP\",\"rounds\":0,\"durationSeconds\":720}").andExpect(status().isOk());
        session(workoutId, TODAY).andExpect(jsonPath("$.data.sections[0].formatLabel").value("AMRAP · 12 min"));

        // Going back to ordinary sets drops the rounds and the clock.
        as(coachJwt, put("/api/v1/library/workout-sections/{id}", sectionId), "{\"format\":\"STRAIGHT\"}")
                .andExpect(jsonPath("$.data.durationSeconds").doesNotExist());
        as(coachJwt, put("/api/v1/library/workout-sections/{id}", sectionId), "{\"rounds\":51}")
                .andExpect(status().isBadRequest());
    }

    @Test
    void exerciseTargets_canBeCleared() throws Exception {
        as(coachJwt, patch("/api/v1/library/workout-sections/{s}/exercises/{e}", sectionId, squatLine),
                "{\"reps\":0,\"weight\":\"\",\"tempo\":\"\",\"rpe\":0}").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.exercises[0].reps").doesNotExist())
                .andExpect(jsonPath("$.data.exercises[0].weight").doesNotExist())
                .andExpect(jsonPath("$.data.exercises[0].tempo").doesNotExist())
                .andExpect(jsonPath("$.data.exercises[0].rpe").doesNotExist())
                .andExpect(jsonPath("$.data.exercises[0].sets").value(3));
    }

    @Test
    void duplicatedWorkout_canBeChangedWithoutTouchingTheOriginal() throws Exception {
        String copy = coachPost("/api/v1/library/workouts/" + workoutId + "/duplicate", "{}")
                .andReturn().getResponse().getContentAsString();
        String copySection = JsonPath.read(copy, "$.data.sections[0].id");
        assertThat(copySection).isNotEqualTo(sectionId);
        as(coachJwt, patch("/api/v1/library/workout-sections/{s}/exercises/{e}", copySection,
                JsonPath.<String>read(copy, "$.data.sections[0].exercises[0].id")), "{\"reps\":5}").andExpect(status().isOk());

        coachGet("/api/v1/library/workouts/" + workoutId)
                .andExpect(jsonPath("$.data.sections[0].exercises[0].reps").value(10));
    }

    // ── Changing a program for one client ─────────────────────────────────────

    @Test
    void customize_changesTheProgramForOneClientOnly() throws Exception {
        String programId = program();
        Client other = client(coachRepository.findByPhone("9700060001").orElseThrow(), "9700060004");
        String assignmentId = assign(programId, TODAY.minusDays(1), client, other);
        complete(TODAY.minusDays(1), set(squatLine, squat, 1, 10, 60)).andExpect(status().isCreated());

        String url = "/api/v1/library/clients/" + client.getId() + "/program-assignments/" + assignmentId + "/customize";
        String copyId = JsonPath.read(coachPost(url, "").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.data.programId");
        assertThat(copyId).isNotEqualTo(programId);
        coachPost(url, "").andExpect(jsonPath("$.data.programId").value(copyId));

        // Yesterday is history and keeps the original; today and tomorrow share one private copy.
        String copy = coachGet("/api/v1/library/programs/" + copyId)
                .andExpect(jsonPath("$.data.clientId").value(client.getId().toString()))
                .andExpect(jsonPath("$.data.clientName").value(client.getName()))
                .andReturn().getResponse().getContentAsString();
        List<String> days = JsonPath.read(copy, "$.data.days[*].workoutId");
        assertThat(days.get(0)).isEqualTo(workoutId);
        assertThat(days.get(1)).isNotEqualTo(workoutId).isEqualTo(days.get(2));

        String privateWorkout = coachGet("/api/v1/library/workouts/" + days.get(1))
                .andExpect(jsonPath("$.data.clientId").value(client.getId().toString()))
                .andReturn().getResponse().getContentAsString();
        as(coachJwt, patch("/api/v1/library/workout-sections/{s}/exercises/{e}",
                JsonPath.<String>read(privateWorkout, "$.data.sections[0].id"),
                JsonPath.<String>read(privateWorkout, "$.data.sections[0].exercises[0].id")), "{\"reps\":5}")
                .andExpect(status().isOk());

        mockMvc.perform(auth(get("/api/v1/portal/workouts"), clientJwt))
                .andExpect(jsonPath("$.data[0].exercises[0].target").value("60kg x 5"));
        mockMvc.perform(auth(get("/api/v1/portal/workouts"), jwt(other)))
                .andExpect(jsonPath("$.data[0].exercises[0].target").value("60kg x 10"));
        mockMvc.perform(auth(get("/api/v1/portal/workouts/missed"), clientJwt)).andExpect(jsonPath("$.data.length()").value(0));

        // The copies stay out of the library, and the client still counts as on the program.
        coachGet("/api/v1/library/programs").andExpect(jsonPath("$.data.length()").value(1));
        coachGet("/api/v1/library/workouts").andExpect(jsonPath("$.data.length()").value(1));
        coachGet("/api/v1/library/workout-sections").andExpect(jsonPath("$.data.length()").value(1));
        coachGet("/api/v1/library/programs/" + programId + "/assignments").andExpect(jsonPath("$.data.length()").value(2));
        coachGet("/api/v1/library/clients/" + client.getId() + "/assignments")
                .andExpect(jsonPath("$.data.programs[0].customized").value(true));
        assertThat(assign(programId, TODAY, client)).isEqualTo(assignmentId);
        as(coachJwt, post("/api/v1/library/programs/{id}/assignments", copyId), "{\"clientIds\":[\"" + other.getId() + "\"]}")
                .andExpect(status().isBadRequest());
    }

    @Test
    void customize_newDayGetsItsOwnCopyOfTheWorkout() throws Exception {
        String assignmentId = assign(program(), TODAY, client);
        String copyId = JsonPath.read(coachPost("/api/v1/library/clients/" + client.getId() + "/program-assignments/"
                + assignmentId + "/customize", "").andReturn().getResponse().getContentAsString(), "$.data.programId");

        String day = "{\"workoutId\":\"" + workoutId + "\"}";
        String fresh = as(coachJwt, put("/api/v1/library/programs/{id}/days/{d}", copyId, 5), day)
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String added = JsonPath.<List<String>>read(fresh, "$.data.days[?(@.dayNumber == 5)].workoutId").getFirst();
        assertThat(added).isNotEqualTo(workoutId);

        // A library section put into the client's workout is copied too; a brand-new one becomes theirs.
        String withLibrarySection = coachPost("/api/v1/library/workouts/" + added + "/sections",
                "{\"sectionId\":\"" + sectionId + "\"}").andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(withLibrarySection, "$.data.sections[*].id")).hasSize(2).doesNotContain(sectionId);
        String blank = id(coachPost("/api/v1/library/workout-sections", "{\"name\":\"Extra\",\"sectionType\":\"FINISHER\"}"));
        String withNew = coachPost("/api/v1/library/workouts/" + added + "/sections", "{\"sectionId\":\"" + blank + "\"}")
                .andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(withNew, "$.data.sections[*].id")).contains(blank);
        coachGet("/api/v1/library/workout-sections").andExpect(jsonPath("$.data.length()").value(1));
    }

    @Test
    void customize_isClosedToOtherCoachesAndClients() throws Exception {
        String assignmentId = assign(program(), TODAY, client);
        String url = "/api/v1/library/clients/" + client.getId() + "/program-assignments/" + assignmentId + "/customize";
        mockMvc.perform(auth(post(url), rivalJwt)).andExpect(status().isNotFound());
        mockMvc.perform(auth(post(url), clientJwt)).andExpect(status().isForbidden());
        mockMvc.perform(post(url)).andExpect(status().isUnauthorized());
        coachPost(url.replace(client.getId().toString(), UUID.randomUUID().toString()), "").andExpect(status().isNotFound());
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private String builtIn(String name) {
        return jdbc.queryForObject("SELECT id::text FROM exercises WHERE coach_id IS NULL AND name = ?", String.class, name);
    }

    /** Days 1 to 3, all the same workout. */
    private String program() throws Exception {
        String programId = id(coachPost("/api/v1/library/programs", "{\"name\":\"Base\",\"weeks\":1}"));
        for (int day = 1; day <= 3; day++) {
            as(coachJwt, put("/api/v1/library/programs/{id}/days/{d}", programId, day),
                    "{\"workoutId\":\"" + workoutId + "\"}").andExpect(status().isOk());
        }
        return programId;
    }

    /** @return the first client's assignment id */
    private String assign(String programId, LocalDate start, Client... clients) throws Exception {
        String ids = String.join(",", List.of(clients).stream().map(c -> "\"" + c.getId() + "\"").toList());
        return JsonPath.read(coachPost("/api/v1/library/programs/" + programId + "/assignments",
                "{\"clientIds\":[" + ids + "],\"startDate\":\"" + start + "\"}")
                .andExpect(status().is2xxSuccessful()).andReturn().getResponse().getContentAsString(), "$.data[0].id");
    }

    private void schedule(String workout, LocalDate date) {
        jdbc.update("INSERT INTO client_workout_schedules (id, coach_id, client_id, workout_id, scheduled_date) "
                + "VALUES (?, ?, ?, ?::uuid, ?)", UUID.randomUUID(), client.getCoachId(), client.getId(), workout, date);
    }

    private String line(String section, String body) throws Exception {
        String res = coachPost("/api/v1/library/workout-sections/" + section + "/exercises", body)
                .andExpect(status().is2xxSuccessful()).andReturn().getResponse().getContentAsString();
        return JsonPath.<List<String>>read(res, "$.data.exercises[*].id").getLast();
    }

    private static String set(String line, String exercise, int number, int reps, int kg) {
        return "{\"sectionExerciseId\":\"" + line + "\",\"exerciseId\":\"" + exercise + "\",\"setNumber\":" + number
                + ",\"reps\":" + reps + ",\"weightKg\":" + kg + "}";
    }

    private ResultActions complete(LocalDate date, String sets) throws Exception {
        return clientPost("/api/v1/portal/workouts/complete",
                "{\"workoutId\":\"" + workoutId + "\",\"date\":\"" + date + "\",\"sets\":[" + sets + "]}");
    }

    private ResultActions session(String workout, LocalDate date) throws Exception {
        return mockMvc.perform(auth(get("/api/v1/portal/workouts/{id}/session", workout).param("date", date.toString()), clientJwt));
    }

    private ResultActions coachGet(String url) throws Exception { return mockMvc.perform(auth(get(url), coachJwt)); }
    private ResultActions coachPost(String url, String body) throws Exception { return as(coachJwt, post(url), body); }
    private ResultActions clientPost(String url, String body) throws Exception { return as(clientJwt, post(url), body); }

    private ResultActions as(String jwt, MockHttpServletRequestBuilder req, String body) throws Exception {
        return mockMvc.perform(auth(req, jwt).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder req, String jwt) {
        return req.header("Authorization", "Bearer " + jwt);
    }

    private static String id(ResultActions result) throws Exception {
        return JsonPath.read(result.andExpect(status().is2xxSuccessful()).andReturn().getResponse().getContentAsString(), "$.data.id");
    }

    private Coach coach(String phone) {
        return coachRepository.save(Coach.builder().phone(phone).name("Logging Coach")
                .trialEndsAt(Instant.now().plusSeconds(14 * 24 * 3600L)).build());
    }

    private Client client(Coach coach, String phone) {
        return clientRepository.save(Client.builder().coachId(coach.getId()).phone(phone).name("Client " + phone)
                .status(Client.Status.ACTIVE).build());
    }

    private String jwt(Client c) {
        return jwtService.generateClientToken(c.getPhone(), c.getId(), c.getCoachId());
    }

    private void cleanup(String phone) {
        coachRepository.findByPhone(phone).ifPresent(c -> {
            for (String table : List.of("client_workout_completions", "client_workout_schedules", "client_workout_assignments",
                    "client_program_assignments")) {
                jdbc.update("DELETE FROM " + table + " WHERE coach_id = ?", c.getId());
            }
            jdbc.update("DELETE FROM program_days WHERE program_id IN (SELECT id FROM programs WHERE coach_id = ?)", c.getId());
            jdbc.update("UPDATE programs SET source_program_id = NULL WHERE coach_id = ?", c.getId());
            jdbc.update("DELETE FROM programs WHERE coach_id = ?", c.getId());
            jdbc.update("DELETE FROM workout_section_assignments WHERE workout_id IN (SELECT id FROM workouts WHERE coach_id = ?)", c.getId());
            jdbc.update("DELETE FROM workouts WHERE coach_id = ?", c.getId());
            jdbc.update("DELETE FROM workout_section_exercises WHERE section_id IN (SELECT id FROM workout_sections WHERE coach_id = ?)", c.getId());
            for (String table : List.of("workout_sections", "exercises", "clients")) {
                jdbc.update("DELETE FROM " + table + " WHERE coach_id = ?", c.getId());
            }
            coachRepository.delete(c);
        });
    }
}
