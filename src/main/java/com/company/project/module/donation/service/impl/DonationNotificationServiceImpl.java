package com.company.project.module.donation.service.impl;

import com.company.project.common.response.PageResponse;
import com.company.project.module.donation.dto.request.DonationListRequest;
import com.company.project.module.donation.dto.response.DonationNoticeResponse;
import com.company.project.module.donation.repository.DonationNoticeRepository;
import com.company.project.module.donation.service.DonationNotificationService;
import com.company.project.module.donation.support.DonationAuthorization;
import com.company.project.module.notification.enums.NotificationStatus;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class DonationNotificationServiceImpl implements DonationNotificationService {
    private final DonationAuthorization auth;
    private final DonationNoticeRepository notices;
    private final EntityManager em;

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResponse<DonationNoticeResponse> inbox(Long callerId, DonationListRequest p) {
        auth.caller(callerId);
        var page = notices.inbox(callerId, PageRequest.of(p.page(), p.size()));
        return PageResponse.from(page, page.stream().map(n -> {
            var donation = n.getDonation();
            var campaign = n.getCampaign();
            var entry = n.getEntry();
            Long refundId = entry == null || entry.getRefundRequest() == null ? null : entry.getRefundRequest().getId();
            if (refundId == null && n.getSourceKey().matches("REFUND_RECEIPT:[0-9]+:[0-9]+")) {
                refundId = Long.valueOf(n.getSourceKey().split(":")[2]);
            }
            Long issueId = entry == null ? null : "OPEN_ISSUE".equals(entry.getKind()) ? entry.getId()
                    : "REVIEW_ISSUE".equals(entry.getKind()) ? entry.getParentEntryId() : null;
            return new DonationNoticeResponse(n.getNotification().getId(),
                    donation == null ? null : donation.getId(), n.getKind(), n.getNotification().getTitle(),
                    n.getNotification().getStatus(), n.getNotification().getCreatedAt(),
                    donation == null ? campaign.getClan().getId() : donation.getClan().getId(),
                    campaign == null ? null : campaign.getId(), refundId, issueId);
        }).toList());
    }

    @Override
    public long unread(Long callerId) {
        auth.caller(callerId);
        return notices.unread(callerId);
    }

    @Override
    @Transactional
    public void read(Long callerId, Long notificationId) {
        var caller = auth.caller(callerId);
        DonationAuthorization.requireId(notificationId);
        Long clanId = notices.visibleClan(callerId, notificationId).orElseThrow(DonationAuthorization::notFound);
        auth.scope(clanId);
        em.createNativeQuery("select id from notifications where id=:id for update")
                .setParameter("id", notificationId).getResultList();
        var notice = notices.visible(callerId, notificationId).orElseThrow(DonationAuthorization::notFound);
        if (notice.getCampaign() != null) {
            auth.reader(caller, clanId);
        }
        em.refresh(notice.getNotification());
        notice.getNotification().setStatus(NotificationStatus.READ);
        em.flush();
    }
}
