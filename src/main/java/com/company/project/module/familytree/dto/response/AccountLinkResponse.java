package com.company.project.module.familytree.dto.response;

import com.company.project.module.familytree.enums.AccountLinkStatus;

import java.time.LocalDateTime;

public record AccountLinkResponse(
        Long id,
        long version,
        Long treeId,
        Long memberId,
        Long targetUserId,
        AccountLinkStatus status,
        LocalDateTime confirmedAt,
        LocalDateTime revokedAt) {}
