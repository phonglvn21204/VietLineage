package com.company.project.module.familytree.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.familytree.dto.request.SiblingOrderRequest;
import com.company.project.module.familytree.dto.response.SiblingOrderResponse;

import org.springframework.data.domain.Pageable;

public interface SiblingOrderService {
    SiblingOrderResponse create(Long treeId, SiblingOrderRequest request);

    PageResponse<SiblingOrderResponse> list(Long treeId, Pageable page);

    void delete(Long treeId, Long id, long version);
}
