package com.company.project.module.familytree.dto.response;

import org.springframework.data.domain.Page;

import java.util.List;
import java.util.Map;

public record MemberSearchPage(
        List<MemberSearchResponse> content,
        int pageNumber,
        int pageSize,
        Long totalElements,
        Integer totalPages,
        Boolean last,
        long scopedTotalElements,
        String completeness,
        Long graphVersion,
        Map<Long, List<Integer>> generationDistances) {
    public static MemberSearchPage from(
            Page<MemberSearchResponse> page,
            boolean limited,
            Long version,
            Map<Long, List<Integer>> distances) {
        return new MemberSearchPage(
                page.getContent(),
                page.getNumber(),
                page.getSize(),
                limited ? null : page.getTotalElements(),
                limited ? null : page.getTotalPages(),
                limited ? null : page.isLast(),
                page.getTotalElements(),
                limited ? "LIMIT_REACHED" : "SCOPE_COMPLETE",
                version,
                distances);
    }

    public List<MemberSearchResponse> getContent() {
        return content;
    }
}
