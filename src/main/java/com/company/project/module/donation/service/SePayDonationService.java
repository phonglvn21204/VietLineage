package com.company.project.module.donation.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.donation.dto.response.SePayBankEventResponse;
import com.company.project.common.integration.sepay.SePayIncomingTransaction;

public interface SePayDonationService {
    Long receive(SePayIncomingTransaction incoming);
    void process(Long id);
    int retryPending(int limit);
    PageResponse<SePayBankEventResponse> list(Long callerId, Long clanId, int page, int size);
    SePayBankEventResponse review(Long callerId, Long clanId, Long eventId, long expectedVersion,
            Long donationId, String decision, String reason);
}
