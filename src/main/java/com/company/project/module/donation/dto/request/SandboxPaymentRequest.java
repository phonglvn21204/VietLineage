package com.company.project.module.donation.dto.request;

/** Legacy sender is optional; new clients send only expectedVersion. */
public record SandboxPaymentRequest(long expectedVersion, String senderAccountNumber) {}
