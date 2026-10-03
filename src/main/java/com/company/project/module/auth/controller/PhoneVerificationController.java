package com.company.project.module.auth.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.module.auth.dto.request.SendPhoneOtpRequest;
import com.company.project.module.auth.dto.request.VerifyPhoneOtpRequest;
import com.company.project.module.auth.service.PhoneVerificationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for phone number verification via Twilio Verify SMS OTP.
 *
 * <p>Both endpoints are under {@code /api/v1/users/me/phone/} and require a
 * valid JWT access token — no changes to {@code SecurityConfig} are needed
 * because {@code anyRequest().authenticated()} already covers them.
 *
 * <p>The authenticated user id is derived exclusively from the JWT principal
 * injected by {@code JwtAuthenticationFilter}. The user id is NEVER read from
 * the request body.
 */
@RestController
@RequestMapping("/api/v1/users/me/phone")
@RequiredArgsConstructor
@Slf4j
public class PhoneVerificationController {

    private final PhoneVerificationService phoneVerificationService;

    /**
     * Step 1: Request an SMS OTP to verify a phone number.
     *
     * <pre>
     * POST /api/v1/users/me/phone/otp
     * Authorization: Bearer &lt;access-token&gt;
     * { "phone": "0912345678" }
     * </pre>
     *
     * <p>Returns 200 on success. Returns 429 if the resend cooldown is active
     * or the hourly cap is reached. Returns 503 if Twilio is unavailable.
     * Returns 409 if the phone is already verified by another user.
     */
    @PostMapping("/otp")
    public ApiResponse<Void> sendOtp(
            @AuthenticationPrincipal Long userId,
            @Valid @RequestBody SendPhoneOtpRequest request) {
        phoneVerificationService.sendOtp(userId, request);
        return ApiResponse.success(
                "Verification code sent. Please check your SMS.", null);
    }

    /**
     * Step 2: Submit the SMS OTP to verify ownership of the phone.
     *
     * <pre>
     * POST /api/v1/users/me/phone/verify
     * Authorization: Bearer &lt;access-token&gt;
     * { "code": "123456" }
     * </pre>
     *
     * <p>Returns 200 and binds the phone to the account on success.
     * Returns 400 for wrong/expired codes or no pending verification.
     * Returns 409 if another user verified the same phone concurrently.
     * Returns 503 if Twilio is unavailable.
     */
    @PostMapping("/verify")
    public ApiResponse<Void> verifyOtp(
            @AuthenticationPrincipal Long userId,
            @Valid @RequestBody VerifyPhoneOtpRequest request) {
        phoneVerificationService.verifyOtp(userId, request);
        return ApiResponse.success("Phone number verified successfully.", null);
    }
}

