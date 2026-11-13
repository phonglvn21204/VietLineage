package com.company.project.module.familytree.dto.response;

import com.company.project.module.familytree.enums.TreeNavigationStatus;
import java.time.Instant;

public record TreeNavigationLinkResponse(Long id, Long sourceMemberId, String sourceMemberName,
        String sourceClanName, String label, TreeNavigationStatus status,
        Long targetTreeId, String targetTreeName, Long targetFocusMemberId, Instant expiresAt,
        String invitationCode) {
}
