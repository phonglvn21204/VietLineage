package com.company.project.module.familytree.mapper;

import com.company.project.module.familytree.dto.response.DuplicateReviewResponse;
import com.company.project.module.familytree.entity.DuplicateSuggestion;
import com.company.project.module.familytree.enums.DuplicateReviewCurrentness;
import org.springframework.stereotype.Component;

@Component
public class DuplicateReviewMapper {
    public DuplicateReviewResponse response(DuplicateSuggestion row, DuplicateReviewCurrentness currentness) {
        return new DuplicateReviewResponse(row.getId(), row.getFamilyTree().getId(),
                row.getSourceMember().getId(), row.getDuplicateMember().getId(), row.getVersion(),
                row.getStatus(), row.getReviewedAt(), row.getObservedTreeVersion(),
                row.getObservedSourceVersion(), row.getObservedDuplicateVersion(),
                row.getDetectionMethod(), currentness);
    }
}

