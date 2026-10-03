package com.company.project.module.auth.dto.request;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

/**
 * Request body for {@code POST /api/v1/users/me/phone/otp}.
 * Contains only the raw phone number as entered by the user.
 * Normalization and validation are performed server-side.
 */
@Getter
@Setter
public class SendPhoneOtpRequest {

    @NotBlank(message = "Phone number must not be blank")
    private String phone;
}

