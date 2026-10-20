package com.company.project.module.familytree.dto.response;

import com.company.project.module.familytree.enums.DuplicateReviewCurrentness;
import com.company.project.module.familytree.enums.DuplicateStatus;
import java.time.Instant;

public record DuplicateReviewResponse(
        Long id, Long treeId, Long sourceMemberId, Long duplicateMemberId, long version,
        DuplicateStatus status, Instant reviewedAt, long observedTreeVersion,
        long observedSourceVersion, long observedDuplicateVersion, String detectionMethod,
        DuplicateReviewCurrentness currentness) {}

