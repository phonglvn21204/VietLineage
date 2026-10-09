package com.company.project.module.familytree.dto.response;

import com.company.project.module.familytree.enums.GenealogyVisibility;

public record SiblingOrderResponse(
        Long id,
        long version,
        Long parentId,
        Long olderMemberId,
        Long youngerMemberId,
        GenealogyVisibility visibility,
        String sourceNote) {}
