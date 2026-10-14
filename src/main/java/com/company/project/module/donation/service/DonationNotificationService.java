package com.company.project.module.donation.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.donation.dto.request.DonationListRequest;
import com.company.project.module.donation.dto.response.DonationNoticeResponse;

public interface DonationNotificationService {
    PageResponse<DonationNoticeResponse> inbox(Long callerId, DonationListRequest page);
    long unread(Long callerId);
    void read(Long callerId, Long notificationId);
}
