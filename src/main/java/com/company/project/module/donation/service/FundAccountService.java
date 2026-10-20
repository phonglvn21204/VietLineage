package com.company.project.module.donation.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.donation.dto.request.DonationListRequest;
import com.company.project.module.donation.dto.request.FundAccountRequest;
import com.company.project.module.donation.dto.response.FundAccountResponse;

public interface FundAccountService {
    FundAccountResponse create(Long callerId, Long clanId, FundAccountRequest request);
    FundAccountResponse update(Long callerId, Long clanId, Long id, FundAccountRequest request);
    PageResponse<FundAccountResponse> list(Long callerId, Long clanId, DonationListRequest request);
}
