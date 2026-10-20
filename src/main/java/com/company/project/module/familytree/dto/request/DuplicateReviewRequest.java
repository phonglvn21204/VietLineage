package com.company.project.module.familytree.dto.request;

import com.company.project.module.familytree.enums.DuplicateReviewAction;

public record DuplicateReviewRequest(
        Long memberAId, Long memberBId, DuplicateReviewAction action,
        long expectedTreeVersion, long expectedAVersion, long expectedBVersion,
        long expectedReviewVersion, String detectionMethod, String snapshotKey) {}

