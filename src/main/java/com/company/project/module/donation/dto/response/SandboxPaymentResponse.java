package com.company.project.module.donation.dto.response;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record SandboxPaymentResponse(Long id, String status, String senderAccountNumber,
        BigDecimal amount, LocalDateTime issuedAt) {}
