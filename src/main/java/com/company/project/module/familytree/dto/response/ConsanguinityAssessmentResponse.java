package com.company.project.module.familytree.dto.response;

import java.util.List;

/** Evidence found in the visible genealogy; UNDETERMINED is never legal clearance. */
public record ConsanguinityAssessmentResponse(
        Long treeId, long graphVersion, Long fromMemberId, Long toMemberId,
        String status, Long commonAncestorId, List<Long> fromPath,
        List<Long> toPath, boolean limitReached) {}
