package com.nutricoach.ai.service;

import com.nutricoach.common.config.OpenAiProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/** The one place that talks to OpenAI. */
@Component
@RequiredArgsConstructor
@EnableConfigurationProperties(OpenAiProperties.class)
public class OpenAiClient {

    /** Enough for most answers. */
    private static final int TOKENS = 16_000;
    private static final String URL = "https://api.openai.com/v1/chat/completions";

    private final OpenAiProperties properties;

    /** True for a key that starts with "local-": callers then use a canned answer and nothing is sent. */
    public boolean isStub() {
        return properties.getApiKey() != null && properties.getApiKey().startsWith("local-");
    }

    /** Asks for a JSON object and returns it as text. */
    public String json(String system, String user, Duration timeout) {
        return send(system, user, Map.of("type", "json_object"), TOKENS, timeout);
    }

    /** The same with the exact shape the answer has to have. */
    public String json(String system, String user, Map<String, Object> schema, int maxTokens, Duration timeout) {
        return send(system, user, shape(schema), maxTokens, timeout);
    }

    /** The same about a photo, with the exact shape the answer has to have. */
    public String jsonAboutPhoto(String system, String user, byte[] photo, String contentType,
                                 Map<String, Object> schema, Duration timeout) {
        List<Map<String, Object>> content = List.of(
                Map.of("type", "text", "text", user),
                Map.of("type", "image_url", "image_url", Map.of(
                        "url", "data:" + contentType + ";base64," + Base64.getEncoder().encodeToString(photo))));
        return send(system, content, shape(schema), TOKENS, timeout);
    }

    /** The answer did not fit, so what came back is cut off. */
    public static class AnswerTooLongException extends RuntimeException {
        public AnswerTooLongException() {
            super("The answer from OpenAI was cut off");
        }
    }

    private static Map<String, Object> shape(Map<String, Object> schema) {
        return Map.of("type", "json_schema", "json_schema", Map.of("name", "answer", "strict", true, "schema", schema));
    }

    private String send(String system, Object user, Map<String, Object> format, int maxTokens, Duration timeout) {
        SimpleClientHttpRequestFactory http = new SimpleClientHttpRequestFactory();
        http.setConnectTimeout(Duration.ofSeconds(10));
        http.setReadTimeout(timeout);
        JsonNode answer = RestClient.builder().requestFactory(http).build().post().uri(URL)
                .header("Authorization", "Bearer " + properties.getApiKey())
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "model", properties.getModel(),
                        // Thinking counts towards the limit, so there is room for both it and the answer.
                        "reasoning_effort", "low",
                        "max_completion_tokens", maxTokens,
                        "response_format", format,
                        "messages", List.of(
                                Map.of("role", "system", "content", system),
                                Map.of("role", "user", "content", user))))
                .retrieve().body(JsonNode.class);
        JsonNode choice = answer == null ? null : answer.path("choices").path(0);
        if (choice != null && "length".equals(choice.path("finish_reason").asString(""))) throw new AnswerTooLongException();
        String text = choice == null ? "" : choice.path("message").path("content").asString("");
        if (text.isBlank()) throw new IllegalStateException("OpenAI returned no answer");
        return text;
    }
}
