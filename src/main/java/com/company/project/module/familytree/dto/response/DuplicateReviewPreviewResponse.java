package com.company.project.module.familytree.dto.response;

import com.company.project.module.familytree.enums.DuplicateReviewAction;
import java.util.List;

public record DuplicateReviewPreviewResponse(
        Long treeId, long treeVersion, Long memberAId, long aVersion, Long memberBId, long bVersion,
        String detectionMethod, String snapshotKey, DuplicateReviewResponse review,
        DuplicateReviewMatchResponse match, List<DuplicateReviewAction> allowedActions) {}

