package com.company.project.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Getter @Setter @Builder
@NoArgsConstructor @AllArgsConstructor
public class VerifyResetOtpResponse {
    private String resetToken;
    private long expiresIn;

    /**
     * When the account's current password was set (null for rows predating the
     * column). Only ever returned after a verified OTP; never fabricated.
     */
    private Instant passwordChangedAt;
}
