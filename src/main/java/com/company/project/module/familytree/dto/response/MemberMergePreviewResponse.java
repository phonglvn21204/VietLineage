package com.company.project.module.familytree.dto.response;

import java.util.List;
import java.util.Map;

public record MemberMergePreviewResponse(
        Long treeId,
        long treeVersion,
        FamilyMemberResponse source,
        FamilyMemberResponse target,
        FamilyMemberResponse projectedTarget,
        Map<String, Long> referenceCounts,
        List<String> conflicts,
        List<String> warnings,
        boolean consentRevocationRequired) {}
