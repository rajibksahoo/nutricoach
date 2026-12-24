package com.nutricoach.client;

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
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@TestPropertySource(properties = "app.msg91.dev-mode=true")
class ClientGroupsAndImportIntegrationTest extends AbstractIntegrationTest {

    private static final String GROUPS = "/api/v1/client-groups";
    private static final String IMPORT = "/api/v1/clients/import";

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired CoachRepository coachRepository;
    @Autowired ClientRepository clientRepository;
    @Autowired JwtService jwtService;
    @Autowired JdbcTemplate jdbc;

    private Coach coach;
    private Coach other;
    private Client asha;
    private Client ravi;
    private Client stranger;
    private String jwt;
    private String otherJwt;

    @BeforeEach
    void setup() {
        for (String phone : List.of("9700094001", "9700094002")) {
            coachRepository.findByPhone(phone).ifPresent(old -> {
                jdbc.update("DELETE FROM client_forms WHERE coach_id = ?", old.getId());
                jdbc.update("DELETE FROM forms WHERE coach_id = ?", old.getId());
                jdbc.update("DELETE FROM client_workout_schedules WHERE coach_id = ?", old.getId());
                jdbc.update("DELETE FROM client_workout_assignments WHERE coach_id = ?", old.getId());
                jdbc.update("DELETE FROM client_program_assignments WHERE coach_id = ?", old.getId());
                jdbc.update("DELETE FROM programs WHERE coach_id = ?", old.getId());
                jdbc.update("DELETE FROM workouts WHERE coach_id = ?", old.getId());
                clientRepository.deleteAll(clientRepository.findAllByCoachId(old.getId()));
                coachRepository.delete(old);
            });
        }
        coach = coach("9700094001");
        other = coach("9700094002");
        asha = client(coach, "9700094003", "Asha Verma");
        ravi = client(coach, "9700094004", "Ravi");
        stranger = client(other, "9700094005", "Not Mine");
        jwt = jwtService.generateToken(coach.getPhone(), coach.getId(), "ROLE_COACH");
        otherJwt = jwtService.generateToken(other.getPhone(), other.getId(), "ROLE_COACH");
    }

    // ── A client becomes active by themselves ─────────────────────────────────

    @Test
    void signingIn_startsANewClient_andIsRememberedOnce() throws Exception {
        signIn(asha);
        assertThat(statusOf(asha)).isEqualTo(Client.Status.ACTIVE);
        Instant first = clientRepository.findById(asha.getId()).orElseThrow().getFirstSignedInAt();
        assertThat(first).isNotNull();

        signIn(asha);
        assertThat(clientRepository.findById(asha.getId()).orElseThrow().getFirstSignedInAt()).isEqualTo(first);
    }

    @Test
    void signingIn_leavesAnInactiveClientInactive() throws Exception {
        asha.setStatus(Client.Status.INACTIVE);
        clientRepository.save(asha);
        signIn(asha);
        assertThat(statusOf(asha)).isEqualTo(Client.Status.INACTIVE);
    }

    @Test
    void beingGivenAWorkoutOrAProgram_startsANewClient() throws Exception {
        String workout = id(send(post("/api/v1/library/workouts"), jwt, Map.of("name", "Legs")));
        send(post("/api/v1/library/workouts/" + workout + "/assignments"), jwt, Map.of("clientIds", List.of(asha.getId())))
                .andExpect(status().is2xxSuccessful());
        assertThat(statusOf(asha)).isEqualTo(Client.Status.ACTIVE);
        assertThat(statusOf(ravi)).isEqualTo(Client.Status.ONBOARDING);

        String program = id(send(post("/api/v1/library/programs"), jwt, Map.of("name", "Base", "weeks", 1, "durationDays", 7)));
        send(post("/api/v1/library/programs/" + program + "/assignments"), jwt,
                Map.of("clientIds", List.of(ravi.getId()), "startDate", LocalDate.now().toString()))
                .andExpect(status().is2xxSuccessful());
        assertThat(statusOf(ravi)).isEqualTo(Client.Status.ACTIVE);
    }

    // ── Groups ────────────────────────────────────────────────────────────────

    @Test
    void groups_canBeMadeChangedAndRemoved() throws Exception {
        String id = id(send(post(GROUPS), jwt, group(" Morning batch ", asha)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.name").value("Morning batch"))
                .andExpect(jsonPath("$.data.clientIds", contains(asha.getId().toString()))));

        send(put(GROUPS + "/" + id), jwt, group("Evening", asha, ravi)).andExpect(status().isOk());
        list(jwt).andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].name").value("Evening"))
                .andExpect(jsonPath("$.data[0].clientIds",
                        containsInAnyOrder(asha.getId().toString(), ravi.getId().toString())));

        // Someone who was deleted is no longer in the group.
        mockMvc.perform(delete("/api/v1/clients/" + ravi.getId()).header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());
        list(jwt).andExpect(jsonPath("$.data[0].clientIds", contains(asha.getId().toString())));

        mockMvc.perform(delete(GROUPS + "/" + id).header("Authorization", "Bearer " + jwt)).andExpect(status().isOk());
        list(jwt).andExpect(jsonPath("$.data").isEmpty());
        assertThat(clientRepository.findByIdAndCoachIdAndDeletedAtIsNull(asha.getId(), coach.getId())).isPresent();
        // The name is free again.
        send(post(GROUPS), jwt, group("Evening")).andExpect(status().isCreated());
    }

    @Test
    void groups_refuseADuplicateNameAndBadRequests() throws Exception {
        String id = id(send(post(GROUPS), jwt, group("Online")));
        send(post(GROUPS), jwt, group("online")).andExpect(status().isConflict());
        send(put(GROUPS + "/" + id), jwt, group("ONLINE", asha)).andExpect(status().isOk());
        send(post(GROUPS), jwt, group("  ")).andExpect(status().isBadRequest());
        send(post(GROUPS), jwt, Map.of("name", "No list")).andExpect(status().isBadRequest());
        mockMvc.perform(get(GROUPS)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(GROUPS).header("Authorization", "Bearer "
                + jwtService.generateClientToken(asha.getPhone(), asha.getId(), coach.getId()))).andExpect(status().isForbidden());
    }

    @Test
    void groups_arePrivateToTheirCoach() throws Exception {
        String id = id(send(post(GROUPS), jwt, group("Mine", asha)));
        list(otherJwt).andExpect(jsonPath("$.data").isEmpty());
        send(put(GROUPS + "/" + id), otherJwt, group("Theirs")).andExpect(status().isNotFound());
        mockMvc.perform(delete(GROUPS + "/" + id).header("Authorization", "Bearer " + otherJwt)).andExpect(status().isNotFound());
        send(post(GROUPS), jwt, group("Bad", stranger)).andExpect(status().isNotFound());
        setGroups(stranger, id).andExpect(status().isNotFound());
        String theirs = id(send(post(GROUPS), otherJwt, group("Theirs")));
        setGroups(asha, theirs).andExpect(status().isNotFound());
    }

    @Test
    void aClientsGroups_canBeSetFromTheClient() throws Exception {
        String a = id(send(post(GROUPS), jwt, group("A", asha, ravi)));
        String b = id(send(post(GROUPS), jwt, group("B")));
        setGroups(asha, b).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value(a))
                .andExpect(jsonPath("$.data[0].clientIds", contains(ravi.getId().toString())))
                .andExpect(jsonPath("$.data[1].clientIds", contains(asha.getId().toString())));
        setGroups(asha).andExpect(status().isOk()).andExpect(jsonPath("$.data[1].clientIds").isEmpty());
    }

    // ── Import ────────────────────────────────────────────────────────────────

    @Test
    void check_reportsEveryRow_andSavesNothing() throws Exception {
        send(post(IMPORT + "/check"), jwt, Map.of("rows", List.of(
                row("Meera Nair", "+91 97000 94010", "meera@example.com", "Fat loss", "Online; Morning"),
                row("Karan", "097000-94011", "", "Get famous", ""),
                row("", "9700094012", "", "", ""),
                row("Bad Number", "12345", "", "", ""),
                row("Bad Email", "9700094013", "nope", "", ""),
                row("Twice", "9700094010", "", "", ""),
                row("Asha again", "9700094003", "", "", ""),
                row("Taken", "9700094005", "", "", ""))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.slotsLeft").value(3))
                .andExpect(jsonPath("$.data.rows[0].phone").value("9700094010"))
                .andExpect(jsonPath("$.data.rows[0].goal").value("WEIGHT_LOSS"))
                .andExpect(jsonPath("$.data.rows[0].groups", contains("Online", "Morning")))
                .andExpect(jsonPath("$.data.rows[0].problem").doesNotExist())
                .andExpect(jsonPath("$.data.rows[1].phone").value("9700094011"))
                .andExpect(jsonPath("$.data.rows[1].problem").doesNotExist())
                .andExpect(jsonPath("$.data.rows[1].note").isNotEmpty())
                .andExpect(jsonPath("$.data.rows[2].problem").value("Name is required"))
                .andExpect(jsonPath("$.data.rows[3].problem").value("Enter a valid 10-digit Indian mobile number"))
                .andExpect(jsonPath("$.data.rows[4].problem").value("Enter a valid email address"))
                .andExpect(jsonPath("$.data.rows[5].problem").value("This number is in the list twice"))
                .andExpect(jsonPath("$.data.rows[6].problem").value("Already your client"))
                .andExpect(jsonPath("$.data.rows[7].problem").value("Already registered with another coach"));
        assertThat(clientRepository.countByCoachIdAndDeletedAtIsNull(coach.getId())).isEqualTo(2);
    }

    @Test
    void import_addsTheGoodRows_upToThePlanLimit_andFillsGroups() throws Exception {
        send(post(GROUPS), jwt, group("online", asha));
        // A trial has room for 5 clients and 2 are taken. The bad row must not use up a place.
        String body = send(post(IMPORT), jwt, Map.of("rows", List.of(
                row("Bad", "1", "", "", "Never made"),
                row("One", "9700094010", "", "muscle gain", "Online"),
                row("Two", "9700094011", "", "", "Online, New group"),
                row("Three", "9700094012", "", "", ""),
                row("Four", "9700094013", "", "", ""))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.rows[0].clientId").doesNotExist())
                .andExpect(jsonPath("$.data.rows[1].clientId").isNotEmpty())
                .andExpect(jsonPath("$.data.rows[4].problem").value("Your plan has no room for more clients"))
                .andReturn().getResponse().getContentAsString();

        assertThat(clientRepository.countByCoachIdAndDeletedAtIsNull(coach.getId())).isEqualTo(5);
        String one = JsonPath.read(body, "$.data.rows[1].clientId");
        String two = JsonPath.read(body, "$.data.rows[2].clientId");
        Client added = clientRepository.findById(UUID.fromString(one)).orElseThrow();
        assertThat(added.getGoal()).isEqualTo(Client.Goal.MUSCLE_GAIN);
        assertThat(added.getStatus()).isEqualTo(Client.Status.ONBOARDING);
        list(jwt).andExpect(jsonPath("$.data[*].name", contains("New group", "online")))
                .andExpect(jsonPath("$.data[0].clientIds", contains(two)))
                .andExpect(jsonPath("$.data[1].clientIds", containsInAnyOrder(asha.getId().toString(), one, two)));
    }

    @Test
    void aDeletedClient_canBeAddedAgain_byHandAndByImport() throws Exception {
        for (Client gone : List.of(asha, ravi)) {
            mockMvc.perform(delete("/api/v1/clients/" + gone.getId()).header("Authorization", "Bearer " + jwt))
                    .andExpect(status().isOk());
        }
        send(post("/api/v1/clients"), jwt, Map.of("name", "Asha", "phone", asha.getPhone())).andExpect(status().isCreated());
        send(post(IMPORT), jwt, Map.of("rows", List.of(
                row("Karan", "9700094011", "", "", ""), row("Ravi", ravi.getPhone(), "", "", ""))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.rows[0].clientId").isNotEmpty())
                .andExpect(jsonPath("$.data.rows[1].clientId").isNotEmpty());
        assertThat(clientRepository.countByCoachIdAndDeletedAtIsNull(coach.getId())).isEqualTo(3);
        // Now that they are back, the number is taken, and the message says by whom.
        send(post("/api/v1/clients"), jwt, Map.of("name", "Asha", "phone", asha.getPhone())).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("A client with this phone number already exists"));
    }

    @Test
    void check_readsNumbersTheWaySheetsAndPhonesWriteThem() throws Exception {
        List<String> written = List.of("\u202a+91 97000 94010\u202c", "+91\u00a097000\u00a094010", "97000\u201194010",
                "00919700094010", "9,700,094,010", "9,70,00,94,010", "9700094010.0", "'9700094010", "+91 09700094010");
        for (String phone : written) {
            send(post(IMPORT + "/check"), jwt, Map.of("rows", List.of(row("X", phone, "", "", ""))))
                    .andExpect(jsonPath("$.data.rows[0].phone").value("9700094010"))
                    .andExpect(jsonPath("$.data.rows[0].problem").doesNotExist());
        }
        // Not Indian, or not one number: shown as it was written.
        for (String phone : List.of("+1 970 009 4010", "+44 9700094010", "9700094010 / 9700094011", "9.70009E+09")) {
            send(post(IMPORT + "/check"), jwt, Map.of("rows", List.of(row("X", phone, "", "", ""))))
                    .andExpect(jsonPath("$.data.rows[0].phone").value(phone))
                    .andExpect(jsonPath("$.data.rows[0].problem").value("Enter a valid 10-digit Indian mobile number"));
        }
    }

    @Test
    void import_cleansInvisibleCharacters() throws Exception {
        send(post(IMPORT), jwt, Map.of("rows", List.of(
                row("\u00a0Zoya\u00a0\u0000\n Khan ", "9700094010", "", "Fat reduction", "Online\nMorning"),
                row("\u00a0", "9700094011", "", "", ""))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.rows[0].name").value("Zoya Khan"))
                .andExpect(jsonPath("$.data.rows[0].goal").value("WEIGHT_LOSS"))
                .andExpect(jsonPath("$.data.rows[0].groups", contains("Online", "Morning")))
                .andExpect(jsonPath("$.data.rows[1].problem").value("Name is required"));
    }

    @Test
    void import_givesEveryoneTheIntakeForms() throws Exception {
        send(post("/api/v1/forms"), jwt, Map.of("name", "Health", "type", "QUESTIONNAIRE", "automatic", true,
                "questions", List.of(Map.of("type", "SHORT_TEXT", "label", "Any injuries?", "required", false, "alertOnYes", false))))
                .andExpect(status().isCreated());
        String body = send(post(IMPORT), jwt, Map.of("rows", List.of(
                row("One", "9700094010", "", "", ""), row("Two", "9700094011", "", "", ""))))
                .andReturn().getResponse().getContentAsString();
        for (int i = 0; i < 2; i++) {
            Integer forms = jdbc.queryForObject("SELECT count(*) FROM client_forms WHERE client_id = ?::uuid", Integer.class,
                    (String) JsonPath.read(body, "$.data.rows[" + i + "].clientId"));
            assertThat(forms).isEqualTo(1);
        }
    }

    @Test
    void import_refusesBadRequestsAndEndedTrials() throws Exception {
        send(post(IMPORT), jwt, Map.of("rows", List.of())).andExpect(status().isBadRequest());
        mockMvc.perform(post(IMPORT).contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isUnauthorized());

        coach.setTrialEndsAt(Instant.now().minusSeconds(60));
        coachRepository.save(coach);
        var rows = Map.of("rows", List.of(row("One", "9700094010", "", "", "")));
        send(post(IMPORT + "/check"), jwt, rows).andExpect(status().isPaymentRequired());
        send(post(IMPORT), jwt, rows).andExpect(status().isPaymentRequired());
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private void signIn(Client client) throws Exception {
        mockMvc.perform(post("/api/v1/client-auth/otp/verify").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("phone", client.getPhone(), "otp", "111111"))))
                .andExpect(status().isOk());
    }

    private Client.Status statusOf(Client client) {
        return clientRepository.findById(client.getId()).orElseThrow().getStatus();
    }

    private ResultActions setGroups(Client client, String... groupIds) throws Exception {
        return send(put("/api/v1/clients/" + client.getId() + "/groups"), jwt, Map.of("groupIds", List.of(groupIds)));
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String token, Object body) throws Exception {
        return mockMvc.perform(request.header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)));
    }

    private ResultActions list(String token) throws Exception {
        return mockMvc.perform(get(GROUPS).header("Authorization", "Bearer " + token)).andExpect(status().isOk());
    }

    private static String id(ResultActions result) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.data.id");
    }

    private static Map<String, Object> group(String name, Client... clients) {
        return Map.of("name", name, "clientIds", List.of(clients).stream().map(Client::getId).toList());
    }

    private static Map<String, String> row(String name, String phone, String email, String goal, String groups) {
        return Map.of("name", name, "phone", phone, "email", email, "goal", goal, "groups", groups);
    }

    private Coach coach(String phone) {
        return coachRepository.save(Coach.builder().phone(phone).name("Coach " + phone)
                .trialEndsAt(Instant.now().plusSeconds(14 * 24 * 3600L)).build());
    }

    private Client client(Coach owner, String phone, String name) {
        return clientRepository.save(Client.builder().coachId(owner.getId()).phone(phone).name(name).build());
    }
}
