package com.company.project.module.notification.dto.response;

import java.time.Instant;

public record PersonalNoticeResponse(Long id, Long sourceId, String category, Long clanId,
        String clanName, String referenceType, Long referenceId, Long branchId, String kind,
        String title, String status, Instant createdAt, Long campaignId, Long refundRequestId, Long issueId) {}
