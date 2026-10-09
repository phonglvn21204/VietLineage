package com.company.project.module.familytree.dto.response;

import com.company.project.module.familytree.enums.PrivacyRequestStatus;

import java.time.LocalDateTime;

public record PrivacyRequestResponse(
        Long id,
        long version,
        Long memberId,
        long memberVersion,
        PrivacyRequestStatus status,
        String scope,
        boolean externalCopiesAttested,
        LocalDateTime completedAt,
        LocalDateTime purgeNotBefore) {}
