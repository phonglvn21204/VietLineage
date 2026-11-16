package com.company.project.module.donation.dto.response;

import java.math.BigDecimal;

public record SandboxRefundResponse(
        Long id,
        Long refundRequestId,
        String status,
        String environment,
        BigDecimal amount,
        String transferCode) {}
