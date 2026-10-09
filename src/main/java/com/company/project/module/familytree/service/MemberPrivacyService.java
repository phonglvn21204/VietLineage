package com.company.project.module.familytree.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.familytree.dto.request.MemberPrivacyRequestBody;
import com.company.project.module.familytree.dto.request.PrivacyProcessRequest;
import com.company.project.module.familytree.dto.response.PrivacyRequestResponse;

import org.springframework.data.domain.Pageable;

public interface MemberPrivacyService {
    PrivacyRequestResponse submit(Long treeId, MemberPrivacyRequestBody request);

    PrivacyRequestResponse get(Long treeId, Long id);

    PageResponse<PrivacyRequestResponse> list(Long treeId, Pageable page);

    PrivacyRequestResponse process(Long treeId, Long id, PrivacyProcessRequest request);
}
