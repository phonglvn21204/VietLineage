package com.company.project.module.familytree.dto.response;

import com.company.project.module.familytree.enums.GenealogyVisibility;

public record MemberNameResponse(
        Long id, String value, String nameType, GenealogyVisibility visibility, String sourceNote) {
    public MemberNameResponse(
            Long id, String value, String nameType, GenealogyVisibility visibility) {
        this(id, value, nameType, visibility, null);
    }
}
