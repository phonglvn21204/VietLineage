package com.company.project.module.familytree.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.familytree.dto.request.AccountLinkRequest;
import com.company.project.module.familytree.dto.response.AccountLinkResponse;

import org.springframework.data.domain.Pageable;

public interface MemberAccountLinkService {
    AccountLinkResponse propose(Long treeId, AccountLinkRequest request);

    AccountLinkResponse get(Long treeId, Long id);

    PageResponse<AccountLinkResponse> list(Long treeId, Pageable page);

    AccountLinkResponse confirm(Long treeId, Long id, long version);

    AccountLinkResponse revoke(Long treeId, Long id, long version);
}
