package com.company.project.module.donation.dto.request;

import java.math.BigDecimal;

public record SandboxRefundRequest(
        long expectedVersion, long expectedRequestVersion, BigDecimal amount) {}
