package com.company.project.module.familytree.service;

import com.company.project.module.familytree.dto.response.MemberDuplicateCandidatesResponse;
import com.company.project.module.familytree.dto.response.MemberDuplicateCheckResponse;
import com.company.project.module.familytree.dto.request.MemberDuplicateCheckRequest;

public interface MemberDuplicateService {
    MemberDuplicateCheckResponse check(Long treeId, MemberDuplicateCheckRequest request);
    MemberDuplicateCandidatesResponse candidates(Long treeId, Long memberId, int limit);
}
