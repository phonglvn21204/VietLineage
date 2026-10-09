package com.company.project.module.familytree.service;

import com.company.project.module.familytree.dto.request.MemberMergeRequest;
import com.company.project.module.familytree.dto.response.FamilyMemberResponse;
import com.company.project.module.familytree.dto.response.MemberMergePreviewResponse;
import com.company.project.module.familytree.dto.response.MemberMergeResponse;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.Set;

public interface MemberLifecycleService {
    FamilyMemberResponse archive(Long treeId, Long memberId, long version, boolean archived);

    MemberMergePreviewResponse preview(
            Long treeId, Long sourceId, Long targetId, Set<String> preferSourceFields);

    MemberMergeResponse merge(Long treeId, MemberMergeRequest request);

    JsonNode recovery(Long treeId, Long recordId);
}
