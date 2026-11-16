package com.company.project.module.donation.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.donation.dto.request.BankHubEventRequest;
import com.company.project.module.donation.dto.request.BankHubLinkRequest;
import com.company.project.module.donation.dto.request.DonationListRequest;
import com.company.project.module.donation.dto.response.BankHubAccountResponse;
import com.company.project.module.donation.dto.response.BankHubLinkResponse;
import com.company.project.module.donation.dto.response.BankHubStatusResponse;

public interface BankHubService {
    BankHubStatusResponse status(Long callerId, Long clanId);

    BankHubLinkResponse createLink(Long callerId, Long clanId, BankHubLinkRequest request);

    PageResponse<BankHubAccountResponse> accounts(Long callerId, Long clanId, DonationListRequest request);

    BankHubAccountResponse refresh(Long callerId, Long clanId, Long accountId, long expectedVersion);

    void receiveEvent(BankHubEventRequest request);

    int retryPendingEvents(int maximum);
}
