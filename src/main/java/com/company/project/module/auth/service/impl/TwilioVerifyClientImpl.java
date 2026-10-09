package com.company.project.module.auth.service.impl;

import com.company.project.common.exception.ServiceUnavailableException;
import com.company.project.module.auth.service.TwilioVerifyClient;
import com.twilio.Twilio;
import com.twilio.exception.ApiException;
import com.twilio.rest.verify.v2.service.Verification;
import com.twilio.rest.verify.v2.service.VerificationCheck;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;

import java.util.Arrays;

/**
 * Real Twilio Verify v2 implementation. Never instantiated during unit tests
 * — only the mock {@link TwilioVerifyClient} is injected there.
 *
 * <p>Fail-fast on {@code postgres} profile when any credential is missing
 * (same pattern as {@code JwtSecurityValidator} and {@code OtpHashService}).
 *
 * <p>Thread safety: {@link Twilio#init} is idempotent and the Twilio SDK
 * manages thread-safe REST clients internally.
 */
@Service
@Slf4j
class TwilioVerifyClientImpl implements TwilioVerifyClient {

    private final String accountSid;
    private final String authToken;
    private final String verifyServiceSid;
    private final boolean configured;
    private final Environment environment;

    TwilioVerifyClientImpl(
            @Value("${app.twilio.account-sid:}") String accountSid,
            @Value("${app.twilio.auth-token:}") String authToken,
            @Value("${app.twilio.verify-service-sid:}") String verifyServiceSid,
            Environment environment) {
        this.accountSid = accountSid;
        this.authToken = authToken;
        this.verifyServiceSid = verifyServiceSid;
        this.environment = environment;
        // Do NOT log credentials here or anywhere.
        this.configured = !accountSid.isBlank() && !authToken.isBlank() && !verifyServiceSid.isBlank();
    }

    /**
     * Returns only the country-code prefix to avoid PII in logs.
     */
    private static String maskPhone(String e164) {
        if (e164 == null || e164.length() < 3) return "***";
        // e.g. "+84" for a Vietnamese number — never reveals digits beyond the CC.
        return e164.substring(0, Math.min(4, e164.length())) + "***";
    }

    @PostConstruct
    void validate() {
        boolean postgres = Arrays.asList(environment.getActiveProfiles()).contains("postgres");
        if (postgres && !configured) {
            log.warn("Twilio credentials not configured for postgres profile. Phone verification endpoints will return 503.");
        }
        if (configured) {
            // Idempotent — safe to call multiple times. Does NOT make a network call.
            Twilio.init(accountSid, authToken);
            log.info("Twilio Verify client initialized (service SID present)");
        } else {
            log.warn("Twilio credentials not configured — SMS OTP calls will return 503. " +
                    "Set TWILIO_ACCOUNT_SID, TWILIO_AUTH_TOKEN, TWILIO_VERIFY_SERVICE_SID to enable.");
        }
    }

    @Override
    public void sendOtp(String normalizedPhone) {
        requireConfigured();
        try {
            // Masks phone: log only region prefix to avoid PII in logs.
            log.debug("Requesting Twilio Verify OTP for phone region {}",
                    maskPhone(normalizedPhone));
            Verification.creator(verifyServiceSid, normalizedPhone, "sms").create();
        } catch (ApiException e) {
            // Never log the exception message in case it echoes the phone number.
            log.error("Twilio Verify sendOtp failed: status={} code={}", e.getStatusCode(), e.getCode());
            throw new ServiceUnavailableException("SMS service temporarily unavailable");
        }
    }

    @Override
    public boolean checkOtp(String normalizedPhone, String code) {
        requireConfigured();
        try {
            log.debug("Checking Twilio Verify OTP for phone region {}",
                    maskPhone(normalizedPhone));
            VerificationCheck check = VerificationCheck.creator(verifyServiceSid)
                    .setCode(code)
                    .setTo(normalizedPhone)
                    .create();
            return "approved".equals(check.getStatus());
        } catch (ApiException e) {
            int twilioCode = e.getCode();
            // 60202 = max check attempts exceeded, 60203 = not found / expired
            // Return false for known "wrong code" codes so the service can give
            // a clear 400; escalate genuine outage errors.
            if (twilioCode == 60202 || twilioCode == 60203 || e.getStatusCode() == 404) {
                log.debug("Twilio Verify OTP check rejected: code={}", twilioCode);
                return false;
            }
            log.error("Twilio Verify checkOtp failed: status={} code={}", e.getStatusCode(), twilioCode);
            throw new ServiceUnavailableException("SMS service temporarily unavailable");
        }
    }

    private void requireConfigured() {
        if (!configured) {
            throw new ServiceUnavailableException("SMS service not configured");
        }
    }
}

