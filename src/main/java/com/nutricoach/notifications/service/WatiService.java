package com.nutricoach.notifications.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.nutricoach.common.config.WatiProperties;
import com.nutricoach.common.exception.NutriCoachException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@EnableConfigurationProperties(WatiProperties.class)
public class WatiService {

    private final WatiProperties watiProperties;
    private final RestClient restClient;

    public WatiService(WatiProperties watiProperties) {
        this.watiProperties = watiProperties;
        SimpleClientHttpRequestFactory http = new SimpleClientHttpRequestFactory();
        http.setConnectTimeout(Duration.ofSeconds(5));
        http.setReadTimeout(Duration.ofSeconds(15));
        this.restClient = RestClient.builder().requestFactory(http).build();
    }

    /**
     * Sends an approved WhatsApp template via WATI's v3 API.
     * In dev mode (token starts with "local-"), logs the message and returns a mock ID.
     *
     * <p>Success means WATI accepted the message, not that WhatsApp delivered it.
     *
     * @param phone  recipient's Indian mobile number, with or without the country code
     * @param params a value for every {{variable}} in the template
     * @return WATI's broadcast id, or "local-mock-id" in dev mode
     */
    public String sendTemplate(String phone, WhatsAppTemplate template, Map<String, String> params) {
        if (watiProperties.getApiToken().startsWith("local-")) {
            log.info("[DEV] WATI {} to {}: {}", template.getTemplateName(), phone, template.render(params));
            return "local-mock-id";
        }

        List<Map<String, String>> customParams = params.entrySet().stream()
                .map(p -> Map.of("name", p.getKey(), "value", singleLine(p.getValue())))
                .toList();
        Map<String, Object> body = Map.of(
                "template_name", template.getTemplateName(),
                "broadcast_name", template.getTemplateName(),
                "recipients", List.of(Map.of(
                        "phone_number", withCountryCode(phone),
                        "custom_params", customParams)));

        try {
            JsonNode response = restClient.post()
                    // The absolute path drops any tenant id from the endpoint WATI's dashboard shows: v3 has none.
                    .uri(URI.create(watiProperties.getApiEndpoint()).resolve("/api/ext/v3/messageTemplates/send"))
                    .header("Authorization", "Bearer " + watiProperties.getApiToken().replaceFirst("^Bearer ", ""))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);
            requireAccepted(response);
            return response.path("broadcast_id").asText();
        } catch (Exception e) {
            log.error("Failed to send WATI template {}: {}", template.getTemplateName(), e.getMessage());
            throw NutriCoachException.badRequest("Failed to send WhatsApp message");
        }
    }

    /** WATI answers 200 even when it refuses, either for the whole request or for the recipient. */
    private static void requireAccepted(JsonNode response) {
        if (response == null || !response.path("success").asBoolean()) {
            throw new IllegalStateException("WATI refused the request: " + response);
        }
        JsonNode recipient = response.path("recipients").path(0);
        if (recipient.isMissingNode() || !recipient.path("errors").isEmpty()) {
            throw new IllegalStateException("WATI refused the recipient: " + recipient.path("errors"));
        }
    }

    /** We store 10-digit numbers; WhatsApp needs the country code. */
    private static String withCountryCode(String phone) {
        String digits = phone.replaceAll("\\D", "");
        return digits.length() == 10 ? "91" + digits : digits;
    }

    /** WhatsApp rejects template values containing line breaks, tabs or runs of spaces. */
    private static String singleLine(String value) {
        return value.replaceAll("\\s+", " ").strip();
    }
}
