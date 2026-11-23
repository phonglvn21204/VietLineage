package com.company.project.common.integration.sepay;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record SePayIncomingTransaction(String bankAccountXid, String transactionId, String gateway,
        String accountNumber, String virtualAccount, String paymentCode, String content, String transferType,
        BigDecimal amount, String referenceCode, LocalDateTime bankOccurredAt, String digest) {
}
