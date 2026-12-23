package com.nutricoach.notifications.service;

import com.nutricoach.common.config.PushProperties;
import com.nutricoach.notifications.entity.PushDevice;
import io.jsonwebtoken.Jwts;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.Map;

/** Push to the Android app, through Firebase Cloud Messaging's HTTP v1 API. */
@Slf4j
@Service
public class FcmSender implements PushSender {

    private static final String TOKEN_URL = "https://oauth2.googleapis.com/token";

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    /** Null when Firebase is not set up. */
    private final ServiceAccount account;

    private String accessToken;
    private Instant accessTokenExpiry = Instant.EPOCH;

    private record ServiceAccount(String projectId, String email, PrivateKey key) {}

    public FcmSender(PushProperties properties, ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        SimpleClientHttpRequestFactory http = new SimpleClientHttpRequestFactory();
        http.setConnectTimeout(Duration.ofSeconds(5));
        http.setReadTimeout(Duration.ofSeconds(10));
        this.restClient = RestClient.builder().requestFactory(http).build();
        this.account = parse(properties.getFirebaseServiceAccount());
    }

    @Override
    public PushDevice.Kind kind() {
        return PushDevice.Kind.ANDROID;
    }

    @Override
    public Result send(PushDevice device, PushMessage message) {
        if (account == null) return Result.FAILED;
        try {
            // Data only, so the app itself builds the notification and knows which screen to open.
            Map<String, Object> body = Map.of("message", Map.of(
                    "token", device.getAddress(),
                    "data", Map.of("title", message.title(), "body", message.body(),
                            "path", message.path(), "tag", message.tag()),
                    "android", Map.of("priority", "HIGH", "ttl", message.ttl().toSeconds() + "s")));

            return restClient.post()
                    .uri("https://fcm.googleapis.com/v1/projects/{project}/messages:send", account.projectId())
                    .header("Authorization", "Bearer " + accessToken())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .exchange((request, response) -> {
                        int status = response.getStatusCode().value();
                        if (status == 200) return Result.SENT;
                        String error = new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8);
                        // A bare 404 can also mean a wrong project id, which must not wipe every device.
                        if (status == 404 && error.contains("UNREGISTERED")) return Result.GONE;
                        log.warn("Firebase refused a push with {}: {}", status, error);
                        return Result.FAILED;
                    });
        } catch (Exception e) {
            log.warn("Firebase push failed for device={}: {}", device.getId(), e.getMessage());
            return Result.FAILED;
        }
    }

    /** Google's tokens last an hour; one is reused until shortly before that. */
    private synchronized String accessToken() {
        Instant now = Instant.now();
        if (now.isBefore(accessTokenExpiry)) return accessToken;

        String assertion = Jwts.builder()
                .issuer(account.email())
                .claim("scope", "https://www.googleapis.com/auth/firebase.messaging")
                .audience().single(TOKEN_URL)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(Duration.ofHours(1))))
                .signWith(account.key(), Jwts.SIG.RS256)
                .compact();
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "urn:ietf:params:oauth:grant-type:jwt-bearer");
        form.add("assertion", assertion);

        JsonNode response = restClient.post().uri(TOKEN_URL)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form).retrieve().body(JsonNode.class);
        accessToken = response.path("access_token").asString();
        accessTokenExpiry = now.plusSeconds(response.path("expires_in").asLong() - 300);
        return accessToken;
    }

    /** A bad key switches Android push off and says so. It must not stop the whole server from starting. */
    private ServiceAccount parse(String config) {
        if (!StringUtils.hasText(config)) return null;
        try {
            String json = config.strip().startsWith("{") ? config
                    : new String(Base64.getMimeDecoder().decode(config), StandardCharsets.UTF_8);
            JsonNode node = objectMapper.readTree(json);
            String pem = node.required("private_key").asString()
                    .replaceAll("-----(BEGIN|END) PRIVATE KEY-----", "");
            PrivateKey key = KeyFactory.getInstance("RSA")
                    .generatePrivate(new PKCS8EncodedKeySpec(Base64.getMimeDecoder().decode(pem)));
            return new ServiceAccount(node.required("project_id").asString(),
                    node.required("client_email").asString(), key);
        } catch (Exception e) {
            // Not the message: a parser error can quote the key.
            log.error("FIREBASE_SERVICE_ACCOUNT is not a valid service account key ({}). Android push is off.",
                    e.getClass().getSimpleName());
            return null;
        }
    }
}
