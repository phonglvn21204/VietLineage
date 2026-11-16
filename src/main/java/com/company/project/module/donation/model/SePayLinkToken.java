package com.company.project.module.donation.model;

import java.time.LocalDateTime;

public record SePayLinkToken(String xid, String hostedLinkUrl, String linkToken, LocalDateTime expiresAt) {
    @Override
    public String toString() {
        return "SePayLinkToken[redacted]";
    }
}
