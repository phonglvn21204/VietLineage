package com.company.project.module.donation.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.donation.dto.request.DonationFinancialRequest;
import com.company.project.module.donation.dto.request.DonationListRequest;
import com.company.project.module.donation.dto.response.DonationCommandResponse;
import com.company.project.module.donation.dto.response.DonationEntryResponse;
import com.company.project.module.donation.dto.response.DonationInstructionsResponse;
import com.company.project.module.donation.dto.response.DonationRefundResponse;
import com.company.project.module.donation.dto.response.DonationResponse;
import com.company.project.module.donation.dto.response.DonationSummaryResponse;
import com.company.project.module.donation.enums.DonationFinancialAction;

public interface DonationFinancialService {
    DonationCommandResponse create(Long caller, Long clan, Long campaign, String key, DonationFinancialRequest request);
    DonationCommandResponse command(Long caller, Long donation, Long child, DonationFinancialAction action, String key, DonationFinancialRequest request);
    DonationResponse detail(Long caller, Long donation);
    PageResponse<DonationResponse> mine(Long caller, DonationListRequest page);
    PageResponse<DonationResponse> ledger(Long caller, Long clan, DonationListRequest page);
    PageResponse<DonationEntryResponse> history(Long caller, Long donation, DonationListRequest page, boolean issues);
    PageResponse<DonationRefundResponse> refunds(Long caller, Long donation, DonationListRequest page);
    DonationInstructionsResponse instructions(Long caller, Long donation);
    DonationSummaryResponse summary(Long caller, Long clan, Long campaign);
}
