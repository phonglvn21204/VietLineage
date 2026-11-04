package com.company.project.module.familytree.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.familytree.dto.request.CreateGenealogyLinkRequest;
import com.company.project.module.familytree.dto.request.GenealogyLinkDecisionRequest;
import com.company.project.module.familytree.dto.response.GenealogyLinkResponse;
import com.company.project.module.familytree.enums.GenealogyLinkStatus;

public interface GenealogyLinkService {
    GenealogyLinkResponse propose(Long clanId, CreateGenealogyLinkRequest request);

    GenealogyLinkResponse decide(Long clanId, Long requestId, GenealogyLinkDecisionRequest request);

    GenealogyLinkResponse cancel(Long clanId, Long requestId);

    GenealogyLinkResponse get(Long clanId, Long requestId);

    PageResponse<GenealogyLinkResponse> list(
            Long clanId, String type, GenealogyLinkStatus status, int page, int size);

    void revokeSharingGrant(Long clanId, Long requestId);
}
