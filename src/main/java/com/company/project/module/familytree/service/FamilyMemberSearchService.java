package com.company.project.module.familytree.service;

import com.company.project.module.familytree.dto.request.MemberSearchRequest;
import com.company.project.module.familytree.dto.response.MemberSearchPage;

public interface FamilyMemberSearchService {
    MemberSearchPage search(Long treeId, MemberSearchRequest request);
}
