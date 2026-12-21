package com.company.project.module.familytree.service;

import com.company.project.module.familytree.dto.request.TreePresentationRequest;
import com.company.project.module.familytree.dto.response.TreePresentationResponse;

public interface TreePresentationService {
    TreePresentationResponse read(Long treeId, String view);
    TreePresentationResponse save(Long treeId, String view, TreePresentationRequest request);
}
