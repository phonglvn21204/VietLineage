package com.company.project.module.familytree.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.familytree.dto.request.DuplicateReviewRequest;
import com.company.project.module.familytree.dto.response.DuplicateReviewCommandResponse;
import com.company.project.module.familytree.dto.response.DuplicateReviewPreviewResponse;
import com.company.project.module.familytree.dto.response.DuplicateReviewResponse;
import com.company.project.module.familytree.enums.DuplicateStatus;

public interface DuplicateReviewService {
    DuplicateReviewPreviewResponse preview(Long treeId, Long a, Long b);
    DuplicateReviewCommandResponse decide(Long treeId, DuplicateReviewRequest request);
    PageResponse<DuplicateReviewResponse> list(Long treeId, DuplicateStatus status, int page, int size);
}

