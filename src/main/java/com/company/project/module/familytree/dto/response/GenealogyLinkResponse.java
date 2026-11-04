package com.company.project.module.familytree.dto.response;

import com.company.project.module.familytree.enums.GenealogyLinkStatus;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.RelationshipType;
import java.time.LocalDateTime;

public record GenealogyLinkResponse(
        Long id,
        Long sourceClanId,
        String sourceClanName,
        Long targetClanId,
        String targetClanName,
        Long sourceMemberId,
        String sourceMemberName,
        Long targetMemberId,
        String targetMemberName,
        RelationshipType relationshipType,
        ParentRole parentRole,
        ParentageKind parentageKind,
        GenealogyLinkStatus status,
        long revision,
        String note,
        Long proposedById,
        String proposedByName,
        Long decidedById,
        String decidedByName,
        LocalDateTime proposedAt,
        LocalDateTime decidedAt) {}
