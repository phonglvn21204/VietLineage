package com.company.project.module.auth.service;

import com.company.project.module.auth.dto.request.SendPhoneOtpRequest;
import com.company.project.module.auth.dto.request.VerifyPhoneOtpRequest;

/**
 * Use-case contract for phone number verification via Twilio Verify SMS OTP.
 *
 * <p>Both operations require an authenticated user id obtained from the
 * security principal — the user id is NEVER supplied by the client in the
 * request body.
 *
 * <p>Following the project's service-interface convention: no Spring
 * annotations here; all transactional/validation annotations live in the
 * implementation class.
 */
public interface PhoneVerificationService {

    /**
     * Validates and normalizes the supplied phone number, checks cooldown/cap,
     * updates the pending-verification state in the database, then asks Twilio
     * to send an SMS OTP to the phone.
     *
     * <p>The DB state is persisted BEFORE the Twilio call so that the cooldown
     * takes effect even if Twilio fails.
     *
     * @param userId  authenticated user id (from JWT principal)
     * @param request contains the raw phone string as entered by the user
     */
    void sendOtp(Long userId, SendPhoneOtpRequest request);

    /**
     * Resolves the pending phone from the server-side DB state, asks Twilio to
     * validate the submitted code against that phone, and — only on approval —
     * persists the phone as verified on the user record.
     *
     * <p>The phone number is NEVER re-read from the client request body.
     *
     * @param userId  authenticated user id (from JWT principal)
     * @param request contains only the OTP code
     */
    void verifyOtp(Long userId, VerifyPhoneOtpRequest request);
}

