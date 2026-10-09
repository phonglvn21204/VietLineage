package com.company.project.module.familytree.dto.response;

import com.company.project.module.familytree.enums.GenealogyVisibility;

import java.util.List;

public record EvidenceResponse(
        Long id,
        long version,
        Long memberId,
        String title,
        String description,
        String sourceType,
        String sourceUrl,
        GenealogyVisibility visibility,
        Long providedById,
        Long checkedById,
        String fileState,
        List<Long> relationshipIds) {}
