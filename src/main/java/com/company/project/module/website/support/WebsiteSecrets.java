package com.company.project.module.website.support;

import com.company.project.module.website.exception.WebsiteException;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

public final class WebsiteSecrets {
    private static final SecureRandom RANDOM = new SecureRandom();

    private WebsiteSecrets() {
    }

    public static String generate() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static String digest(String value) {
        if (value == null || !value.matches("[A-Za-z0-9_-]{43}")
                || !Base64.getUrlEncoder().withoutPadding().encodeToString(Base64.getUrlDecoder().decode(value)).equals(value)) {
            throw WebsiteException.invalid();
        }
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.US_ASCII)));
        } catch (GeneralSecurityException ex) {
            throw WebsiteException.unavailable();
        }
    }

    public static int shard(String peer, byte[] key) {
        if (peer == null || peer.length() > 64 || !peer.matches("[0-9a-fA-F:.]+") || key == null || key.length < 32) {
            throw WebsiteException.unavailable();
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return 1 + (mac.doFinal(peer.getBytes(StandardCharsets.US_ASCII))[0] & 127);
        } catch (GeneralSecurityException ex) {
            throw WebsiteException.unavailable();
        }
    }
}
