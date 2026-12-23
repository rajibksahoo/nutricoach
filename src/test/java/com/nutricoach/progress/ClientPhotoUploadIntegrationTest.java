package com.nutricoach.progress;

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
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** A client adding and removing their own progress photos. */
class ClientPhotoUploadIntegrationTest extends AbstractIntegrationTest {

    private static final String URL = "/api/v1/portal/progress/photos";
    private static final LocalDate TODAY = LocalDate.now();

    @Autowired MockMvc mockMvc;
    @Autowired CoachRepository coachRepository;
    @Autowired ClientRepository clientRepository;
    @Autowired JwtService jwtService;
    @Autowired JdbcTemplate jdbc;

    private Coach coach;
    private Client asha, ravi;
    private String coachJwt, rivalJwt, ashaJwt, raviJwt;

    @BeforeEach
    void setup() {
        cleanup("9700090001");
        cleanup("9700090002");
        coach = coach("9700090001");
        Coach rival = coach("9700090002");
        coachJwt = jwtService.generateToken(coach.getPhone(), coach.getId(), "ROLE_COACH");
        rivalJwt = jwtService.generateToken(rival.getPhone(), rival.getId(), "ROLE_COACH");
        asha = client("9700090003", "Asha");
        ravi = client("9700090004", "Ravi");
        ashaJwt = jwtService.generateClientToken(asha.getPhone(), asha.getId(), coach.getId());
        raviJwt = jwtService.generateClientToken(ravi.getPhone(), ravi.getId(), coach.getId());
    }

    @Test
    void upload_showsUpForTheClientAndTheCoach() throws Exception {
        String photo = upload("FRONT");
        upload("SIDE");

        get(URL, ashaJwt).andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(2)))
                .andExpect(jsonPath("$.data[0].id").value(photo))
                .andExpect(jsonPath("$.data[0].loggedDate").value(TODAY.toString()))
                .andExpect(jsonPath("$.data[0].downloadUrl").isNotEmpty());
        get("/api/v1/clients/" + asha.getId() + "/progress/photos", coachJwt).andExpect(jsonPath("$.data", hasSize(2)));
        // Both photos share one progress entry.
        get("/api/v1/portal/progress", ashaJwt).andExpect(jsonPath("$.data", hasSize(1)));
    }

    @Test
    void delete_removesTheEntryOnlyWhenNothingElseIsInIt() throws Exception {
        delete(URL + "/" + upload("FRONT"), ashaJwt).andExpect(status().isOk());
        get("/api/v1/portal/progress", ashaJwt).andExpect(jsonPath("$.data", hasSize(0)));

        String photo = upload("FRONT");
        post("/api/v1/portal/progress", ashaJwt, "{\"loggedDate\":\"" + TODAY + "\",\"weightKg\":61}").andExpect(status().isCreated());
        delete(URL + "/" + photo, ashaJwt).andExpect(status().isOk());
        get("/api/v1/portal/progress", ashaJwt).andExpect(jsonPath("$.data[0].weightKg").value(61));
        delete(URL + "/" + photo, ashaJwt).andExpect(status().isNotFound());
    }

    @Test
    void photos_arePrivateToTheClient() throws Exception {
        String photo = upload("BACK");

        // Ravi has the same coach, which is the only thing the photo row itself records.
        get(URL, raviJwt).andExpect(jsonPath("$.data", hasSize(0)));
        delete(URL + "/" + photo, raviJwt).andExpect(status().isNotFound());
        get("/api/v1/clients/" + asha.getId() + "/progress/photos", rivalJwt).andExpect(status().isNotFound());
        get(URL, coachJwt).andExpect(status().isForbidden());
        get(URL, null).andExpect(status().isUnauthorized());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM progress_photos WHERE id = ?", Integer.class, UUID.fromString(photo)))
                .isEqualTo(1);
    }

    @Test
    void upload_rejectsOtherFilesAndPoses() throws Exception {
        post(URL, ashaJwt, body("FRONT").replace("image/jpeg", "application/pdf")).andExpect(status().isBadRequest());
        post(URL, ashaJwt, body("TOP")).andExpect(status().isBadRequest());
        post(URL, ashaJwt, "{\"photoType\":\"FRONT\",\"contentType\":\"image/jpeg\"}").andExpect(status().isBadRequest());
    }

    private String upload(String type) throws Exception {
        return JsonPath.read(post(URL, ashaJwt, body(type)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.uploadUrl").isNotEmpty())
                .andReturn().getResponse().getContentAsString(), "$.data.photoId");
    }

    private static String body(String type) {
        return "{\"loggedDate\":\"" + TODAY + "\",\"photoType\":\"" + type + "\",\"contentType\":\"image/jpeg\"}";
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
    private ResultActions delete(String url, String jwt) throws Exception { return call(HttpMethod.DELETE, url, jwt, null); }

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
