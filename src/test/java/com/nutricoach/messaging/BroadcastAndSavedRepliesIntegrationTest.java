package com.nutricoach.messaging;

import com.nutricoach.AbstractIntegrationTest;
import com.nutricoach.client.entity.Client;
import com.nutricoach.client.repository.ClientRepository;
import com.nutricoach.coach.entity.Coach;
import com.nutricoach.coach.repository.CoachRepository;
import com.nutricoach.common.security.JwtService;
import com.nutricoach.messaging.entity.Message;
import com.nutricoach.messaging.repository.MessageRepository;
import com.nutricoach.messaging.repository.SavedReplyRepository;
import com.nutricoach.messaging.service.MessageNotifier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class BroadcastAndSavedRepliesIntegrationTest extends AbstractIntegrationTest {

    private static final String BROADCAST = "/api/v1/messages/broadcast";
    private static final String REPLIES = "/api/v1/saved-replies";

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired CoachRepository coachRepository;
    @Autowired ClientRepository clientRepository;
    @Autowired MessageRepository messageRepository;
    @Autowired SavedReplyRepository savedReplyRepository;
    @Autowired JwtService jwtService;
    @MockitoBean MessageNotifier messageNotifier;

    private Coach coach;
    private Client asha;
    private Client ravi;
    private Client stranger;
    private String coachJwt;
    private String otherCoachJwt;

    @BeforeEach
    void setup() {
        for (String phone : List.of("9700093001", "9700093002")) {
            coachRepository.findByPhone(phone).ifPresent(old -> {
                clientRepository.findAllByCoachId(old.getId()).forEach(c -> messageRepository.deleteAll(thread(old, c)));
                clientRepository.deleteAll(clientRepository.findAllByCoachId(old.getId()));
                savedReplyRepository.deleteAll(savedReplyRepository.findAll().stream()
                        .filter(r -> r.getCoachId().equals(old.getId())).toList());
                coachRepository.delete(old);
            });
        }
        coach = coach("9700093001");
        Coach other = coach("9700093002");
        asha = client(coach, "9700093003", "Asha Verma");
        ravi = client(coach, "9700093004", " Ravi");
        stranger = client(other, "9700093005", "Not Mine");
        coachJwt = jwtService.generateToken(coach.getPhone(), coach.getId(), "ROLE_COACH");
        otherCoachJwt = jwtService.generateToken(other.getPhone(), other.getId(), "ROLE_COACH");
    }

    @Test
    void broadcast_reachesEachClientInTheirOwnChat_withTheirOwnName() throws Exception {
        messageRepository.save(Message.builder().coachId(coach.getId()).clientId(ravi.getId())
                .senderType(Message.SenderType.COACH).content("Earlier").build());

        send(post(BROADCAST), coachJwt, broadcast(" Hi {name}, no class on Friday. ", asha.getId(), ravi.getId()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.sent").value(2));

        assertThat(thread(coach, asha)).extracting(Message::getContent).containsExactly("Hi Asha, no class on Friday.");
        assertThat(thread(coach, ravi)).extracting(Message::getContent)
                .containsExactly("Earlier", "Hi Ravi, no class on Friday.");
        // Ravi had not read the earlier message, so he must not get a second ping for this one.
        verify(messageNotifier).notifyClient(coach.getId(), asha.getId(), false);
        verify(messageNotifier).notifyClient(coach.getId(), ravi.getId(), true);
    }

    @Test
    void broadcast_withSomeoneElsesClient_sendsNothingAtAll() throws Exception {
        send(post(BROADCAST), coachJwt, broadcast("Hello", asha.getId(), stranger.getId()))
                .andExpect(status().isNotFound());

        assertThat(thread(coach, asha)).isEmpty();
        assertThat(messageRepository.findAll()).noneMatch(m -> m.getClientId().equals(stranger.getId()));
        verify(messageNotifier, never()).notifyClient(any(), any(), anyBoolean());
    }

    @Test
    void broadcast_rejectsBadRequests() throws Exception {
        send(post(BROADCAST), coachJwt, broadcast("Hello")).andExpect(status().isBadRequest());
        send(post(BROADCAST), coachJwt, broadcast("  ", asha.getId())).andExpect(status().isBadRequest());
        send(post(BROADCAST), coachJwt, broadcast("x".repeat(2001), asha.getId())).andExpect(status().isBadRequest());
        mockMvc.perform(post(BROADCAST).contentType(MediaType.APPLICATION_JSON)
                        .content(broadcast("Hello", asha.getId())))
                .andExpect(status().isUnauthorized());
        String clientJwt = jwtService.generateClientToken(asha.getPhone(), asha.getId(), coach.getId());
        send(post(BROADCAST), clientJwt, broadcast("Hello", asha.getId())).andExpect(status().isForbidden());
    }

    @Test
    void savedReplies_canBeAddedChangedAndRemoved() throws Exception {
        String id = objectMapper.readTree(send(post(REPLIES), coachJwt, reply(" Well done {name}! "))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.content").value("Well done {name}!"))
                .andReturn().getResponse().getContentAsString()).at("/data/id").asString();

        send(put(REPLIES + "/" + id), coachJwt, reply("Great work")).andExpect(status().isOk());
        list(coachJwt).andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].content").value("Great work"));

        mockMvc.perform(delete(REPLIES + "/" + id).header("Authorization", "Bearer " + coachJwt))
                .andExpect(status().isOk());
        list(coachJwt).andExpect(jsonPath("$.data.length()").value(0));
        send(put(REPLIES + "/" + id), coachJwt, reply("Back?")).andExpect(status().isNotFound());
    }

    @Test
    void savedReplies_arePrivateToTheirCoach() throws Exception {
        String id = objectMapper.readTree(send(post(REPLIES), coachJwt, reply("Mine"))
                .andReturn().getResponse().getContentAsString()).at("/data/id").asString();

        list(otherCoachJwt).andExpect(jsonPath("$.data.length()").value(0));
        send(put(REPLIES + "/" + id), otherCoachJwt, reply("Theirs")).andExpect(status().isNotFound());
        mockMvc.perform(delete(REPLIES + "/" + id).header("Authorization", "Bearer " + otherCoachJwt))
                .andExpect(status().isNotFound());
        list(coachJwt).andExpect(jsonPath("$.data[0].content").value("Mine"));

        send(post(REPLIES), coachJwt, reply(" ")).andExpect(status().isBadRequest());
        mockMvc.perform(get(REPLIES)).andExpect(status().isUnauthorized());
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private ResultActions send(MockHttpServletRequestBuilder request, String jwt, String body) throws Exception {
        return mockMvc.perform(request.header("Authorization", "Bearer " + jwt)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions list(String jwt) throws Exception {
        return mockMvc.perform(get(REPLIES).header("Authorization", "Bearer " + jwt)).andExpect(status().isOk());
    }

    private String broadcast(String content, UUID... clientIds) {
        return objectMapper.writeValueAsString(Map.of("clientIds", List.of(clientIds), "content", content));
    }

    private String reply(String content) {
        return objectMapper.writeValueAsString(Map.of("content", content));
    }

    private List<Message> thread(Coach owner, Client client) {
        return messageRepository.findByCoachIdAndClientIdOrderByCreatedAtAsc(owner.getId(), client.getId());
    }

    private Coach coach(String phone) {
        return coachRepository.save(Coach.builder().phone(phone).name("Coach " + phone)
                .trialEndsAt(Instant.now().plusSeconds(14 * 24 * 3600L)).build());
    }

    private Client client(Coach owner, String phone, String name) {
        return clientRepository.save(Client.builder().coachId(owner.getId()).phone(phone).name(name)
                .status(Client.Status.ACTIVE).build());
    }
}
