package com.company.project.module.familytree.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.familytree.dto.request.EvidenceRequest;
import com.company.project.module.familytree.dto.request.EvidenceUploadRequest;
import com.company.project.module.familytree.dto.response.EvidenceFileResponse;
import com.company.project.module.familytree.dto.response.EvidenceResponse;

import org.springframework.data.domain.Pageable;

public interface SourceEvidenceService {
    EvidenceResponse create(Long treeId, EvidenceRequest request);

    EvidenceResponse update(Long treeId, Long id, EvidenceRequest request);

    EvidenceResponse get(Long treeId, Long id);

    PageResponse<EvidenceResponse> list(Long treeId, Long memberId, Pageable page);

    EvidenceFileResponse upload(Long treeId, Long id, EvidenceUploadRequest request);

    EvidenceResponse verify(Long treeId, Long id, long version);

    EvidenceFileResponse download(Long treeId, Long id);
}
