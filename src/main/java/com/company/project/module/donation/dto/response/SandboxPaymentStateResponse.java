package com.company.project.module.donation.dto.response;

public record SandboxPaymentStateResponse(boolean enabled, String environment,
        SandboxPaymentResponse attempt) {}
