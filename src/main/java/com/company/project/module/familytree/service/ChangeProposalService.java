package com.company.project.module.familytree.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.familytree.dto.request.ProposalRequest;
import com.company.project.module.familytree.dto.request.ProposalReviewRequest;
import com.company.project.module.familytree.dto.response.GenealogyHistoryResponse;
import com.company.project.module.familytree.dto.response.ProposalResponse;

import org.springframework.data.domain.Pageable;

public interface ChangeProposalService {
    ProposalResponse propose(Long treeId, ProposalRequest request);

    ProposalResponse get(Long treeId, Long id);

    PageResponse<ProposalResponse> list(Long treeId, Pageable page);

    ProposalResponse review(Long treeId, Long id, ProposalReviewRequest request);

    PageResponse<GenealogyHistoryResponse> history(Long treeId, Pageable page);
}
