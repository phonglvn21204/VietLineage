package com.company.project.module.donation.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Normalized LIST response; IPN uses a different wire schema and must be parsed separately. */
public record SePayTransaction(String transactionId, LocalDateTime transactionDate, String bankAccountXid,
        String companyXid, String brandName, String accountNumber, String virtualAccount,
        String virtualAccountXid, String referenceNumber, String transferType, BigDecimal amount,
        String content, String paymentCode) {
}
