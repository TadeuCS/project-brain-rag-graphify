package com.portfolio.contracts.web;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;

public class HmacSha256Verifier {

    private static final String PREFIX = "sha256=";
    private final String secret;

    public HmacSha256Verifier(String secret) {
        this.secret = secret == null ? "" : secret;
    }

    public String sign(String body) {
        return sign(body.getBytes(StandardCharsets.UTF_8));
    }

    public String sign(byte[] body) {
        if (secret.isEmpty()) {
            return "";
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(body));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC unavailable", e);
        }
    }

    /** Constant-time comparison; an empty secret or missing signature never validates. */
    public boolean verify(String body, String signature) {
        return verify(body.getBytes(StandardCharsets.UTF_8), signature);
    }

    /** Verifies over the raw request bytes, so charset decoding can never change what was signed. */
    public boolean verify(byte[] body, String signature) {
        if (secret.isEmpty() || signature == null || signature.isBlank()) {
            return false;
        }
        String received = signature.startsWith(PREFIX) ? signature.substring(PREFIX.length()) : signature;
        return MessageDigest.isEqual(
                sign(body).getBytes(StandardCharsets.UTF_8),
                received.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8));
    }
}
