package com.company.project.module.subscription.dto.response;

import java.math.BigDecimal;

public record SubscriptionTransferResponse(String environment, String bankCode, String accountNumber,
        String holderName, BigDecimal amount, String transferContent, String qrUrl) {
}
