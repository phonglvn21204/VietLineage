package com.company.project.module.familytree.dto.request;

import com.company.project.module.familytree.enums.BranchStatus;
import java.util.Set;

public record BranchRequest(String name, String description, Long rootMemberId, Long parentBranchId,
        BranchStatus status, Long expectedVersion, Set<String> providedFields) {
    public boolean has(String field) {
        return providedFields.contains(field);
    }
}
