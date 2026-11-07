package com.company.project.module.familytree.dto.response;

import com.company.project.module.familytree.enums.GenealogyLinkInvitationStatus;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.RelationshipType;
import java.time.LocalDateTime;

public record GenealogyLinkInvitationResponse(
        Long id,
        String code,
        Long clanId,
        String clanName,
        Long memberId,
        String memberName,
        RelationshipType relationshipType,
        ParentRole parentRole,
        ParentageKind parentageKind,
        GenealogyLinkInvitationStatus status,
        long revision,
        String note,
        LocalDateTime expiresAt,
        Long acceptedClanId,
        String acceptedClanName,
        Long acceptedMemberId,
        String acceptedMemberName,
        Long acceptedByUserId,
        String acceptedByUserName,
        LocalDateTime acceptedAt,
        Long linkRequestId,
        Long createdByUserId,
        String createdByUserName,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {}
