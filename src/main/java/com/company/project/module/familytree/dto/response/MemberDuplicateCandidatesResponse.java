package com.company.project.module.familytree.dto.response;

import java.util.List;

/** Scores rank manual review, not identity probabilities or permission to merge. */
public record MemberDuplicateCandidatesResponse(
        Long treeId,
        long treeVersion,
        Long sourceMemberId,
        long sourceVersion,
        String detectionMethod,
        int totalCandidates,
        int limit,
        boolean hasMore,
        List<MemberDuplicateCandidateResponse> candidates) {}
