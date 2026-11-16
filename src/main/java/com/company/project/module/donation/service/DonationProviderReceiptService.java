package com.company.project.module.donation.service;

import com.company.project.module.donation.enums.ProviderReceiptResult;
import java.math.BigDecimal;
import java.time.LocalDateTime;

public interface DonationProviderReceiptService {
    ProviderReceiptResult confirm(Long donationId, Long providerEventId, String environment,
            String bankAccountXid, String transactionId, BigDecimal amount, LocalDateTime bankOccurredAt);
}
