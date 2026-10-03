package com.company.project.module.auth.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/**
 * Request body for {@code POST /api/v1/users/me/phone/verify}.
 * Contains only the OTP code submitted by the user.
 * The phone number to verify against is resolved server-side from the
 * pending verification state — never trusted from the client.
 */
@Getter
@Setter
public class VerifyPhoneOtpRequest {

    @NotBlank(message = "Verification code must not be blank")
    @Size(min = 4, max = 10, message = "Verification code must be between 4 and 10 characters")
    private String code;
}

