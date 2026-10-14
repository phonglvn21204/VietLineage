package com.company.project.module.donation.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.donation.dto.request.CampaignCommandRequest;
import com.company.project.module.donation.dto.request.CampaignRequest;
import com.company.project.module.donation.dto.request.DonationListRequest;
import com.company.project.module.donation.dto.response.DonationCampaignResponse;
import com.company.project.module.donation.enums.DonationCampaignStatus;

public interface DonationCampaignService {
    DonationCampaignResponse create(Long callerId, Long clanId, CampaignRequest request);
    DonationCampaignResponse update(Long callerId, Long clanId, Long id, CampaignRequest request);
    DonationCampaignResponse command(Long callerId, Long clanId, Long id,
            CampaignCommandRequest request, DonationCampaignStatus target);
    DonationCampaignResponse detail(Long callerId, Long clanId, Long id);
    PageResponse<DonationCampaignResponse> list(Long callerId, Long clanId, DonationListRequest request);
}
