package com.company.project.module.familytree.service;

import com.company.project.module.familytree.dto.response.FamilyGraphResponse;
import com.company.project.module.familytree.enums.GraphDirection;
import com.company.project.module.familytree.model.FamilyGraphSnapshot;

import java.util.Set;

public interface FamilyGraphService {
    FamilyGraphSnapshot snapshot(Long treeId, boolean includeArchived, Set<Long> requiredIds);

    FamilyGraphResponse graph(
            Long treeId,
            Long focusId,
            GraphDirection direction,
            int depth,
            int maxNodes,
            int maxEdges,
            boolean includeArchived);
}
