package com.company.project.module.auth.service;


/**
 * Abstraction over the Twilio Verify v2 API.
 *
 * <p>Exists solely as a testability seam: production code uses
 * {@link com.company.project.module.auth.service.impl.TwilioVerifyClientImpl}, while
 * unit tests inject a mock. Running {@code mvn test} will NEVER contact Twilio
 * because no test instantiates the real implementation.
 *
 * <p>Phone numbers passed to both methods must already be normalized to E.164
 * format (e.g. {@code +84912345678}).
 */
public interface TwilioVerifyClient {

    /**
     * Requests Twilio to send an SMS OTP to {@code normalizedPhone}.
     *
     * <p>Twilio generates the code; we do not see it. A successful call means
     * the SMS was accepted for delivery — not that it was received. Do NOT
     * treat this as proof of delivery.
     *
     * @param normalizedPhone E.164 phone number
     * @throws com.twilio.exception.ApiException                                on Twilio API errors
     * @throws com.company.project.common.exception.ServiceUnavailableException if credentials are missing or the provider is unreachable
     */
    void sendOtp(String normalizedPhone);

    /**
     * Asks Twilio whether {@code code} is the correct OTP for
     * {@code normalizedPhone}.
     *
     * @param normalizedPhone E.164 phone number
     * @param code            OTP code submitted by the user
     * @return {@code true} if and only if Twilio returns status {@code "approved"}
     * @throws com.twilio.exception.ApiException                                on Twilio API errors
     * @throws com.company.project.common.exception.ServiceUnavailableException if credentials are missing or the provider is unreachable
     */
    boolean checkOtp(String normalizedPhone, String code);
}

