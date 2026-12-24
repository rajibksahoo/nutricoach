package com.nutricoach.notifications.service;

import com.nutricoach.common.config.PushProperties;
import com.nutricoach.notifications.entity.PushDevice;
import io.jsonwebtoken.Jwts;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.AlgorithmParameters;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPrivateKeySpec;
import java.security.spec.ECPublicKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;

/**
 * Push to browsers. The message is encrypted for that browser (RFC 8291) and the request is signed
 * with our own key pair (VAPID, RFC 8292), so no account with Google, Apple or Mozilla is needed.
 */
@Slf4j
@Service
public class WebPushSender implements PushSender {

    /**
     * The address comes from the browser and is a URL we then call, so anything but a real push service
     * is refused. Otherwise anyone signed in could make the server call hosts inside our own network.
     */
    private static final List<String> PUSH_HOSTS = List.of(
            "fcm.googleapis.com", ".push.services.mozilla.com", ".push.apple.com", ".notify.windows.com");

    private static final int RECORD_SIZE = 4096;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final PushProperties properties;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;

    public WebPushSender(PushProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        SimpleClientHttpRequestFactory http = new SimpleClientHttpRequestFactory();
        http.setConnectTimeout(Duration.ofSeconds(5));
        http.setReadTimeout(Duration.ofSeconds(10));
        this.restClient = RestClient.builder().requestFactory(http).build();
    }

    /** The key browsers subscribe with, or null when browser push is not set up. */
    public String publicKey() {
        return StringUtils.hasText(properties.getVapidPublicKey())
                && StringUtils.hasText(properties.getVapidPrivateKey()) ? properties.getVapidPublicKey() : null;
    }

    /** Whether a browser could really have sent these. */
    public static boolean isValidSubscription(String address, String p256dh, String auth) {
        try {
            URI uri = URI.create(address);
            String host = uri.getHost();
            byte[] key = decode(p256dh);
            return "https".equals(uri.getScheme()) && host != null && uri.getUserInfo() == null && uri.getPort() == -1
                    && PUSH_HOSTS.stream().anyMatch(h -> h.startsWith(".") ? host.endsWith(h) : host.equals(h))
                    && key.length == 65 && key[0] == 4 && decode(auth).length == 16;
        } catch (IllegalArgumentException | NullPointerException e) {
            return false;
        }
    }

    @Override
    public PushDevice.Kind kind() {
        return PushDevice.Kind.WEB;
    }

    @Override
    public Result send(PushDevice device, PushMessage message) {
        if (publicKey() == null) return Result.FAILED;
        try {
            byte[] payload = objectMapper.writeValueAsBytes(Map.of("title", message.title(), "body", message.body(),
                    "path", message.path(), "tag", message.tag()));
            byte[] salt = new byte[16];
            RANDOM.nextBytes(salt);
            URI address = URI.create(device.getAddress());

            int status = restClient.post().uri(address)
                    .header("Authorization", "vapid t=" + vapidToken(address) + ", k=" + publicKey())
                    .header("Content-Encoding", "aes128gcm")
                    .header("TTL", String.valueOf(message.ttl().toSeconds()))
                    .header("Urgency", "high")
                    .contentType(MediaType.APPLICATION_OCTET_STREAM)
                    .body(encrypt(payload, decode(device.getP256dh()), decode(device.getAuth()), newKeyPair(), salt))
                    .exchange((request, response) -> response.getStatusCode().value());

            if (status >= 200 && status < 300) return Result.SENT;
            if (status == 404 || status == 410) return Result.GONE;
            log.warn("Web push refused with {} by {}", status, address.getHost());
        } catch (Exception e) {
            log.warn("Web push failed for device={}: {}", device.getId(), e.getMessage());
        }
        return Result.FAILED;
    }

    private String vapidToken(URI address) throws GeneralSecurityException {
        PrivateKey key = KeyFactory.getInstance("EC").generatePrivate(
                new ECPrivateKeySpec(new BigInteger(1, decode(properties.getVapidPrivateKey())), curve()));
        return Jwts.builder()
                .audience().single(address.getScheme() + "://" + address.getHost())
                .expiration(Date.from(Instant.now().plus(Duration.ofHours(12))))
                .subject(properties.getVapidSubject())
                .signWith(key, Jwts.SIG.ES256)
                .compact();
    }

    // ── Encryption, RFC 8291 and RFC 8188 ─────────────────────────────────────

    /** One encrypted record with its header. {@code ours} and {@code salt} must be new for every message. */
    static byte[] encrypt(byte[] message, byte[] browserKey, byte[] authSecret, KeyPair ours, byte[] salt)
            throws GeneralSecurityException {
        byte[] ourKey = encodePoint(((ECPublicKey) ours.getPublic()).getW());

        KeyAgreement agreement = KeyAgreement.getInstance("ECDH");
        agreement.init(ours.getPrivate());
        agreement.doPhase(KeyFactory.getInstance("EC").generatePublic(
                new ECPublicKeySpec(decodePoint(browserKey), curve())), true);

        byte[] secret = hkdf(authSecret, agreement.generateSecret(),
                concat("WebPush: info\0".getBytes(StandardCharsets.US_ASCII), browserKey, ourKey), 32);
        byte[] key = hkdf(salt, secret, "Content-Encoding: aes128gcm\0".getBytes(StandardCharsets.US_ASCII), 16);
        byte[] nonce = hkdf(salt, secret, "Content-Encoding: nonce\0".getBytes(StandardCharsets.US_ASCII), 12);

        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
        // The trailing 2 marks the last record.
        byte[] body = cipher.doFinal(concat(message, new byte[] {2}));

        return concat(salt, ByteBuffer.allocate(4).putInt(RECORD_SIZE).array(),
                new byte[] {(byte) ourKey.length}, ourKey, body);
    }

    private static KeyPair newKeyPair() throws GeneralSecurityException {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"));
        return generator.generateKeyPair();
    }

    /** HKDF with SHA-256, for outputs of up to 32 bytes. */
    private static byte[] hkdf(byte[] salt, byte[] input, byte[] info, int length) throws GeneralSecurityException {
        byte[] prk = hmac(salt, input);
        return Arrays.copyOf(hmac(prk, concat(info, new byte[] {1})), length);
    }

    private static byte[] hmac(byte[] key, byte[] data) throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        return mac.doFinal(data);
    }

    static ECParameterSpec curve() throws GeneralSecurityException {
        AlgorithmParameters parameters = AlgorithmParameters.getInstance("EC");
        parameters.init(new ECGenParameterSpec("secp256r1"));
        return parameters.getParameterSpec(ECParameterSpec.class);
    }

    /** 0x04, then x and y at 32 bytes each. */
    static ECPoint decodePoint(byte[] raw) {
        return new ECPoint(new BigInteger(1, Arrays.copyOfRange(raw, 1, 33)),
                new BigInteger(1, Arrays.copyOfRange(raw, 33, 65)));
    }

    private static byte[] encodePoint(ECPoint point) {
        return concat(new byte[] {4}, fixed32(point.getAffineX()), fixed32(point.getAffineY()));
    }

    /** BigInteger drops leading zeros and may add a sign byte; the format needs exactly 32. */
    private static byte[] fixed32(BigInteger value) {
        byte[] raw = value.toByteArray();
        byte[] out = new byte[32];
        int n = Math.min(raw.length, 32);
        System.arraycopy(raw, raw.length - n, out, 32 - n, n);
        return out;
    }

    private static byte[] concat(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] part : parts) out.writeBytes(part);
        return out.toByteArray();
    }

    private static byte[] decode(String base64Url) {
        return Base64.getUrlDecoder().decode(base64Url);
    }
}
