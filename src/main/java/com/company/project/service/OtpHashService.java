package com.company.project.service;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * HMAC-SHA256 with a server-side pepper for short OTP codes. A plain hash of
 * a 6-digit code is offline-brute-forceable in milliseconds once the table
 * leaks (~1M candidates); the pepper makes that infeasible without the
 * secret. Long high-entropy tokens (reset/refresh JWTs) do not need this.
 */
@Component
public class OtpHashService {

    private static final String DEV_DEFAULT_PEPPER = "dev-only-otp-pepper-change-in-production";

    private final String pepper;
    private final Environment environment;

    public OtpHashService(
            @Value("${app.otp.pepper:" + DEV_DEFAULT_PEPPER + "}") String pepper,
            Environment environment) {
        this.pepper = pepper;
        this.environment = environment;
    }

    @PostConstruct
    void validate() {
        boolean postgres = Arrays.asList(environment.getActiveProfiles()).contains("postgres");
        if (postgres && DEV_DEFAULT_PEPPER.equals(pepper)) {
            throw new IllegalStateException(
                    "OTP_PEPPER env must be set when running postgres profile");
        }
    }

    public String hash(String otp) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(
                    pepper.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(
                    mac.doFinal(otp.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new IllegalStateException("HmacSHA256 not available", e);
        }
    }

    public boolean matches(String otp, String expectedHash) {
        return MessageDigest.isEqual(
                hash(otp).getBytes(StandardCharsets.UTF_8),
                expectedHash.getBytes(StandardCharsets.UTF_8));
    }
}
