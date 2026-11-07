package com.company.project.module.familytree.dto.response;

import com.company.project.module.familytree.enums.GenealogyLinkInvitationStatus;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.RelationshipType;
import java.time.LocalDateTime;

public record GenealogyLinkInvitationPreviewResponse(
        String code,
        Long inviterClanId,
        String inviterClanName,
        Long inviterMemberId,
        String inviterMemberName,
        String inviterMemberGender,
        RelationshipType relationshipType,
        ParentRole parentRole,
        ParentageKind parentageKind,
        String note,
        GenealogyLinkInvitationStatus status,
        LocalDateTime expiresAt,
        LocalDateTime createdAt,
        boolean expired) {}
