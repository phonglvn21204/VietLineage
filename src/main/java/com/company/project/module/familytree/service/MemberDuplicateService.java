package com.company.project.module.familytree.service;

import com.company.project.module.familytree.dto.response.MemberDuplicateCandidatesResponse;

public interface MemberDuplicateService {
    MemberDuplicateCandidatesResponse candidates(Long treeId, Long memberId, int limit);
}
