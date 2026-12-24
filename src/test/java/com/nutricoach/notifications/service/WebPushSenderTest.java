package com.nutricoach.notifications.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.spec.ECPrivateKeySpec;
import java.security.spec.ECPublicKeySpec;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

class WebPushSenderTest {

    private static final String BROWSER_KEY =
            "BCVxsr7N_eNgVRqvHtD0zTZsEc6-VV-JvLexhqUzORcxaOzi6-AYWXvTBHm4bjyPjs7Vd8pZGH6SRpkNtoIAiw4";
    private static final String BROWSER_SECRET = "BTBZMqHH6r4Tts7J_aSIgg";

    /** The worked example in RFC 8291, appendix A. A browser silently drops anything encrypted wrongly. */
    @Test
    void encryptsExactlyLikeTheStandardsExample() throws Exception {
        KeyFactory ec = KeyFactory.getInstance("EC");
        KeyPair ours = new KeyPair(
                ec.generatePublic(new ECPublicKeySpec(WebPushSender.decodePoint(decode(
                        "BP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A8")),
                        WebPushSender.curve())),
                ec.generatePrivate(new ECPrivateKeySpec(
                        new BigInteger(1, decode("yfWPiYE-n46HLnH0KqZOF1fJJU3MYrct3AELtAQ-oRw")), WebPushSender.curve())));

        byte[] sent = WebPushSender.encrypt(
                "When I grow up, I want to be a watermelon".getBytes(StandardCharsets.US_ASCII),
                decode(BROWSER_KEY), decode(BROWSER_SECRET), ours, decode("DGv6ra1nlYgDCS1FRnbzlw"));

        assertThat(Base64.getUrlEncoder().withoutPadding().encodeToString(sent)).isEqualTo(
                "DGv6ra1nlYgDCS1FRnbzlwAAEABBBP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8w"
                        + "EqKK6PBru3jl7A_yl95bQpu6cVPTpK4Mqgkf1CXztLVBSt2Ks3oZwbuwXPXLWyouBWLVWGNWQexSgSxsj_Qulcy4a-fN");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://fcm.googleapis.com/fcm/send/abc",
            "https://updates.push.services.mozilla.com/wpush/v2/abc",
            "https://web.push.apple.com/abc",
            "https://wns2-pn1p.notify.windows.com/w/?token=abc"})
    void acceptsRealPushServices(String address) {
        assertThat(WebPushSender.isValidSubscription(address, BROWSER_KEY, BROWSER_SECRET)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "http://fcm.googleapis.com/x",
            "https://localhost/x",
            "https://169.254.169.254/latest/meta-data",
            "https://fcm.googleapis.com.evil.example/x",
            "https://evilfcm.googleapis.com/x",
            "https://fcm.googleapis.com@10.0.0.1/x",
            "https://fcm.googleapis.com:8443/x",
            "not a url"})
    void refusesToCallAnythingElse(String address) {
        assertThat(WebPushSender.isValidSubscription(address, BROWSER_KEY, BROWSER_SECRET)).isFalse();
    }

    @Test
    void refusesMissingOrBrokenKeys() {
        String address = "https://fcm.googleapis.com/fcm/send/abc";
        assertThat(WebPushSender.isValidSubscription(address, null, null)).isFalse();
        assertThat(WebPushSender.isValidSubscription(address, "AAAA", BROWSER_SECRET)).isFalse();
        assertThat(WebPushSender.isValidSubscription(address, BROWSER_KEY, "not base64!")).isFalse();
    }

    private static byte[] decode(String s) {
        return Base64.getUrlDecoder().decode(s);
    }
}
