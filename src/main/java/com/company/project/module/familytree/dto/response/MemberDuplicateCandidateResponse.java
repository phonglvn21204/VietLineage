package com.company.project.module.familytree.dto.response;

import com.company.project.module.familytree.enums.DuplicateMatchSignal;
import com.company.project.module.familytree.enums.DuplicateMatchWarning;

import java.util.List;

public record MemberDuplicateCandidateResponse(
        Long memberId,
        long version,
        String fullName,
        int rankingScore,
        List<DuplicateMatchSignal> signals,
        List<DuplicateMatchWarning> warnings) {}
