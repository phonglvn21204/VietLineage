package com.company.project.module.donation.mapper;

import com.company.project.module.donation.dto.response.SePayBankEventResponse;
import com.company.project.module.donation.entity.SePayBankEvent;
import org.springframework.stereotype.Component;

@Component
public class SePayBankEventMapper {
    public SePayBankEventResponse response(SePayBankEvent e) {
        return new SePayBankEventResponse(e.getId(), e.getVersion(), e.getStatus(), e.getReason(),
                e.getTransactionId(), e.getBankAccountXid(), e.getTransferType(), e.getAmount(),
                e.getContent(), e.getBankOccurredAt(), e.getDonationId(), e.getReviewReason(), e.getProcessedAt());
    }
}
