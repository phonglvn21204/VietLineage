package com.company.project.module.donation.repository;

import com.company.project.module.donation.dto.request.DonationListRequest;
import com.company.project.module.donation.entity.DonationCampaign;
import org.springframework.data.domain.Page;

import java.util.Optional;

public interface DonationCampaignReadRepository {
    Page<DonationCampaign> findVisible(Long clanId, boolean owner, DonationListRequest request);
    Optional<DonationCampaign> findVisibleById(Long clanId, Long id, boolean owner);
}
