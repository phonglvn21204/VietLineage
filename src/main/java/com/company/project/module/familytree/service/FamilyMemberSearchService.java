package com.company.project.module.familytree.service;

import com.company.project.module.familytree.dto.request.MemberSearchRequest;
import com.company.project.module.familytree.dto.response.MemberSearchPage;
import com.company.project.module.familytree.dto.response.ClanMemberSearchResponse;
import com.company.project.common.response.PageResponse;

public interface FamilyMemberSearchService {
    PageResponse<ClanMemberSearchResponse> searchInClan(Long clanId, Long treeId, String q, int page, int size);

    MemberSearchPage search(Long treeId, MemberSearchRequest request);
}
