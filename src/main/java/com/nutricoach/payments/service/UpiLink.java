package com.nutricoach.payments.service;

import org.springframework.web.util.UriUtils;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;

/** The link and QR code content every UPI app understands (NPCI's UPI linking specification). */
final class UpiLink {

    private UpiLink() {}

    /** @param upiId already checked, so its "@" can stay as it is: not every app decodes it */
    static String to(String upiId, String payeeName, long amountPaise, String note) {
        return "upi://pay?pa=" + upiId
                + "&pn=" + encode(payeeName)
                + "&am=" + BigDecimal.valueOf(amountPaise, 2).toPlainString()
                + "&cu=INR"
                // Some apps refuse a note with anything but letters, digits and spaces.
                + "&tn=" + encode(note.replaceAll("[^\\p{Alnum} ]+", " ").replaceAll(" +", " ").strip());
    }

    private static String encode(String value) {
        return UriUtils.encode(value, StandardCharsets.UTF_8);
    }
}
