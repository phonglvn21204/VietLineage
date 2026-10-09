package com.company.project.module.familytree.repository;

import com.company.project.module.familytree.dto.request.MemberSearchRequest;
import com.company.project.module.familytree.dto.response.MemberSearchResponse;

import org.springframework.data.domain.Page;

import java.util.Set;

public interface FamilyMemberSearchRepository {
    Page<MemberSearchResponse> searchMembers(
            MemberSearchRequest request, boolean owner, Set<Long> graphIds);
}
