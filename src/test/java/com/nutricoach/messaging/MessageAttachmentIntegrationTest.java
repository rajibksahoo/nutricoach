package com.nutricoach.messaging;

import com.nutricoach.AbstractIntegrationTest;
import com.nutricoach.client.entity.Client;
import com.nutricoach.client.repository.ClientRepository;
import com.nutricoach.coach.entity.Coach;
import com.nutricoach.coach.repository.CoachRepository;
import com.nutricoach.common.security.JwtService;
import com.nutricoach.messaging.repository.MessageRepository;
import com.nutricoach.notifications.repository.NotificationLogRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Photos, videos and voice notes in chat. The "local-" storage key makes every link a dummy one. */
class MessageAttachmentIntegrationTest extends AbstractIntegrationTest {

    private static final String PORTAL = "/api/v1/portal/messages";
    private static final long MB = 1024 * 1024;

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired CoachRepository coachRepository;
    @Autowired ClientRepository clientRepository;
    @Autowired MessageRepository messageRepository;
    @Autowired NotificationLogRepository notificationLogRepository;
    @Autowired JwtService jwtService;

    private Client client;
    private Client sibling;       // same coach
    private Client strangerClient;
    private String coachJwt;
    private String clientJwt;
    private String strangerJwt;

    @BeforeEach
    void setup() {
        Coach coach = freshCoach("9700000101");
        Coach stranger = freshCoach("9700000199");
        client = saveClient(coach, "9700000102", "Asha");
        sibling = saveClient(coach, "9700000103", "Bala");
        strangerClient = saveClient(stranger, "9700000198", "Chitra");
        coachJwt = jwtService.generateToken(coach.getPhone(), coach.getId(), "ROLE_COACH");
        strangerJwt = jwtService.generateToken(stranger.getPhone(), stranger.getId(), "ROLE_COACH");
        clientJwt = jwtService.generateClientToken(client.getPhone(), client.getId(), coach.getId());
    }

    @Test
    void aClientsPhotoReachesTheCoach_andListsSayPhoto() throws Exception {
        String key = startUpload(PORTAL, clientJwt, "image/jpeg");

        postJson(PORTAL, clientJwt, Map.of("attachmentKey", key))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.content").value(""))
                .andExpect(jsonPath("$.data.attachment.type").value("IMAGE"));

        getAs(coachJwt, thread(client))
                .andExpect(jsonPath("$.data[0].senderType").value("CLIENT"))
                .andExpect(jsonPath("$.data[0].attachment.url").value(containsString(key)));
        getAs(coachJwt, "/api/v1/messages/conversations")
                .andExpect(jsonPath("$.data[0].lastMessage").value("Photo"));
        getAs(coachJwt, "/api/v1/clients/" + client.getId() + "/activity")
                .andExpect(jsonPath("$.data[0].summary").value("Sent: Photo"));
        getAs(coachJwt, "/api/v1/coach/dashboard/overview")
                .andExpect(jsonPath("$.data.activity[0].summary").value("Sent: Photo"));
    }

    @Test
    void aCoachsVoiceNoteReachesTheClient_withItsLength() throws Exception {
        String key = startUpload(thread(client), coachJwt, "audio/webm");

        postJson(thread(client), coachJwt, Map.of("attachmentKey", key, "attachmentSeconds", 12))
                .andExpect(status().isCreated());

        getAs(clientJwt, PORTAL)
                .andExpect(jsonPath("$.data[0].attachment.type").value("AUDIO"))
                .andExpect(jsonPath("$.data[0].attachment.seconds").value(12));
    }

    @Test
    void aCaptionIsKept_andIsWhatListsShow() throws Exception {
        String key = startUpload(thread(client), coachJwt, "video/mp4");

        postJson(thread(client), coachJwt, Map.of("content", " Keep your back flat ", "attachmentKey", key))
                .andExpect(jsonPath("$.data.content").value("Keep your back flat"))
                .andExpect(jsonPath("$.data.attachment.type").value("VIDEO"));

        getAs(coachJwt, "/api/v1/messages/conversations")
                .andExpect(jsonPath("$.data[0].lastMessage").value("Keep your back flat"));
    }

    @Test
    void aTextMessageHasNoAttachment() throws Exception {
        postJson(PORTAL, clientJwt, Map.of("content", "Hi"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.attachment").doesNotExist());
    }

    @Test
    void nothingToSend_returns400() throws Exception {
        postJson(PORTAL, clientJwt, Map.of()).andExpect(status().isBadRequest());
        postJson(PORTAL, clientJwt, Map.of("content", "   ")).andExpect(status().isBadRequest());
    }

    // ── What may be uploaded ─────────────────────────────────────────────────

    @ParameterizedTest
    @CsvSource({
            "image/jpeg, 10, .jpg", "video/mp4, 100, .mp4", "video/quicktime, 100, .mov",
            "video/webm, 100, .webm", "audio/mp4, 10, .m4a", "audio/webm, 10, .weba",
    })
    void eachKindIsAcceptedUpToItsLimit(String contentType, long maxMb, String extension) throws Exception {
        start(PORTAL, clientJwt, contentType, maxMb * MB)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.attachmentKey").value(endsWith(extension)));
        start(PORTAL, clientJwt, contentType, maxMb * MB + 1)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("This file is too big. The limit is " + maxMb + " MB."));
    }

    @ParameterizedTest
    @ValueSource(strings = {"text/html", "image/svg+xml", "application/pdf", "IMAGE/JPEG", ""})
    void otherFiles_return400(String contentType) throws Exception {
        start(thread(client), coachJwt, contentType, 100).andExpect(status().isBadRequest());
    }

    @Test
    void startUpload_withoutASize_returns400() throws Exception {
        postJson(PORTAL + "/attachments", clientJwt, Map.of("contentType", "image/jpeg"))
                .andExpect(status().isBadRequest());
        start(PORTAL, clientJwt, "image/jpeg", 0).andExpect(status().isBadRequest());
    }

    // ── Who may do what ──────────────────────────────────────────────────────

    @Test
    void aKeyFromAnotherChat_isRefused() throws Exception {
        String siblings = startUpload(thread(sibling), coachJwt, "image/jpeg");
        String strangers = startUpload(thread(strangerClient), strangerJwt, "image/jpeg");

        for (String key : new String[] {siblings, strangers}) {
            postJson(PORTAL, clientJwt, Map.of("attachmentKey", key)).andExpect(status().isBadRequest());
            postJson(thread(client), coachJwt, Map.of("attachmentKey", key)).andExpect(status().isBadRequest());
        }
        assertThat(messageRepository.findByCoachIdAndClientIdOrderByCreatedAtAsc(client.getCoachId(), client.getId()))
                .isEmpty();
    }

    @Test
    void aMadeUpKey_isRefused() throws Exception {
        String folder = "chat/%s/%s/".formatted(client.getCoachId(), client.getId());
        for (String key : new String[] {
                "", "photos/x.jpg", folder, folder + "me.jpg", folder + UUID.randomUUID() + ".html",
                folder + "../" + sibling.getId() + "/" + UUID.randomUUID() + ".jpg"}) {
            postJson(PORTAL, clientJwt, Map.of("attachmentKey", key)).andExpect(status().isBadRequest());
        }
    }

    @Test
    void anotherCoachsClient_returns404() throws Exception {
        start(thread(client), strangerJwt, "image/jpeg", 100).andExpect(status().isNotFound());
    }

    @Test
    void theWrongRole_returns403_andNoToken_returns401() throws Exception {
        start(thread(client), clientJwt, "image/jpeg", 100).andExpect(status().isForbidden());
        start(PORTAL, coachJwt, "image/jpeg", 100).andExpect(status().isForbidden());
        mockMvc.perform(post(PORTAL + "/attachments").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private String thread(Client c) {
        return "/api/v1/messages/clients/" + c.getId();
    }

    private ResultActions start(String chat, String jwt, String contentType, long sizeBytes) throws Exception {
        return postJson(chat + "/attachments", jwt, Map.of("contentType", contentType, "sizeBytes", sizeBytes));
    }

    private String startUpload(String chat, String jwt, String contentType) throws Exception {
        JsonNode data = objectMapper.readTree(start(chat, jwt, contentType, 100)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("data");
        assertThat(data.get("uploadUrl").asString()).contains(data.get("attachmentKey").asString());
        return data.get("attachmentKey").asString();
    }

    private ResultActions postJson(String url, String jwt, Map<String, ?> body) throws Exception {
        return mockMvc.perform(post(url).header("Authorization", "Bearer " + jwt)
                .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)));
    }

    private ResultActions getAs(String jwt, String url) throws Exception {
        return mockMvc.perform(get(url).header("Authorization", "Bearer " + jwt)).andExpect(status().isOk());
    }

    private Coach freshCoach(String phone) {
        coachRepository.findByPhone(phone).ifPresent(old -> {
            clientRepository.findAllByCoachId(old.getId()).forEach(c -> {
                messageRepository.deleteAll(
                        messageRepository.findByCoachIdAndClientIdOrderByCreatedAtAsc(old.getId(), c.getId()));
                notificationLogRepository.deleteAll(
                        notificationLogRepository.findByCoachIdAndClientIdOrderByCreatedAtDesc(old.getId(), c.getId()));
            });
            clientRepository.deleteAll(clientRepository.findAllByCoachId(old.getId()));
            coachRepository.delete(old);
        });
        return coachRepository.save(Coach.builder().phone(phone).name("Attachment Coach")
                .trialEndsAt(Instant.now().plusSeconds(14 * 24 * 3600L)).build());
    }

    private Client saveClient(Coach coach, String phone, String name) {
        return clientRepository.save(Client.builder().coachId(coach.getId()).phone(phone).name(name)
                .status(Client.Status.ACTIVE).build());
    }
}
