package com.nutricoach.notifications.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nutricoach.common.config.WatiProperties;
import com.nutricoach.common.exception.NutriCoachException;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.InetSocketAddress;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Checks the actual HTTP request against WATI's v3 contract, using a stand-in server. */
class WatiServiceTest {

    private static final String ACCEPTED =
            "{\"success\":true,\"broadcast_id\":\"b-1\",\"recipients\":[{\"phone_number\":\"919876543210\",\"errors\":[]}]}";
    private static final Map<String, String> PARAMS = Map.of("name", "Asha", "link", "https://x.in/portal/chat");

    private final WatiProperties props = new WatiProperties();
    private HttpServer server;
    private volatile String reply = ACCEPTED;
    private volatile String path;
    private volatile String auth;
    private volatile JsonNode body;

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/", exchange -> {
            path = exchange.getRequestURI().toString();
            auth = exchange.getRequestHeaders().getFirst("Authorization");
            body = new ObjectMapper().readTree(exchange.getRequestBody().readAllBytes());
            byte[] out = reply.getBytes();
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, out.length);
            exchange.getResponseBody().write(out);
            exchange.close();
        });
        server.start();
        props.setApiEndpoint("http://localhost:" + server.getAddress().getPort() + "/12345"); // tenant id, as WATI shows it
        props.setApiToken("secret");
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private String send(String phone, Map<String, String> params) {
        return new WatiService(props).sendTemplate(phone, WhatsAppTemplate.NEW_MESSAGE, params);
    }

    @Test
    void sendsTheTemplateInWatisV3Shape() {
        assertThat(send("9876543210", PARAMS)).isEqualTo("b-1");

        assertThat(path).isEqualTo("/api/ext/v3/messageTemplates/send");
        assertThat(auth).isEqualTo("Bearer secret");
        assertThat(body.path("template_name").asText()).isEqualTo("nutricoach_new_message");
        assertThat(body.path("broadcast_name").asText()).isNotBlank();
        JsonNode recipient = body.path("recipients").path(0);
        assertThat(recipient.path("phone_number").asText()).isEqualTo("919876543210");
        assertThat(recipient.path("custom_params")).hasSize(2)
                .anySatisfy(p -> {
                    assertThat(p.path("name").asText()).isEqualTo("name");
                    assertThat(p.path("value").asText()).isEqualTo("Asha");
                });
    }

    @Test
    void doesNotDoubleTheCountryCode_andFlattensLineBreaks() {
        send("+91 98765 43210", Map.of("name", "Asha\n  Rao"));

        JsonNode recipient = body.path("recipients").path(0);
        assertThat(recipient.path("phone_number").asText()).isEqualTo("919876543210");
        assertThat(recipient.path("custom_params").path(0).path("value").asText()).isEqualTo("Asha Rao");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"success\":false,\"error\":\"template not found\"}",
            "{\"success\":true,\"recipients\":[]}",
            "{\"success\":true,\"recipients\":[{\"errors\":[\"Broadcast is not allowed for this contact.\"]}]}"
    })
    void aRefusalWithStatus200_isAFailure(String refusal) {
        reply = refusal;
        assertThatThrownBy(() -> send("9876543210", PARAMS)).isInstanceOf(NutriCoachException.class);
    }

    @Test
    void anUnreachableServer_isAFailure() {
        props.setApiEndpoint("http://localhost:1");
        assertThatThrownBy(() -> send("9876543210", PARAMS)).isInstanceOf(NutriCoachException.class);
    }

    @Test
    void localToken_sendsNothing() {
        props.setApiToken("local-token");
        assertThat(send("9876543210", PARAMS)).isEqualTo("local-mock-id");
        assertThat(path).isNull();
    }

    /** Meta rejects a template whose body starts or ends with a variable. */
    @ParameterizedTest
    @EnumSource(WhatsAppTemplate.class)
    void templateBodies_canBeApproved(WhatsAppTemplate template) {
        assertThat(template.getBody()).doesNotStartWith("{{").doesNotEndWith("}}").contains("{{name}}");
        assertThat(template.getTemplateName()).matches("[a-z0-9_]+");
    }
}
