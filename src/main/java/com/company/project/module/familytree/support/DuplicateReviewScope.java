package com.company.project.module.familytree.support;

import com.company.project.module.familytree.entity.DuplicateSuggestion;
import com.company.project.module.familytree.enums.DuplicateReviewOrigin;
import com.company.project.module.familytree.enums.DuplicateReviewCurrentness;
import com.company.project.module.familytree.model.DuplicateDetectionSnapshot;
import org.springframework.data.jpa.domain.Specification;

public final class DuplicateReviewScope {
    private DuplicateReviewScope() {}

    public static Specification<DuplicateSuggestion> eligible(Long treeId) {
        return (r, q, cb) -> cb.and(
                cb.equal(r.get("recordOrigin"), DuplicateReviewOrigin.MVP),
                cb.equal(r.get("familyTree").get("id"), treeId),
                DuplicateDetectionReader.eligible(r.get("sourceMember"), cb, treeId),
                DuplicateDetectionReader.eligible(r.get("duplicateMember"), cb, treeId));
    }

    public static DuplicateReviewCurrentness currentness(DuplicateSuggestion review,
            DuplicateDetectionSnapshot snapshot, DuplicateDetectionReader reader) {
        if (!review.getReviewer().getId().equals(snapshot.tree().getClan().getOwner().getId())) {
            return DuplicateReviewCurrentness.STALE_REVIEWER;
        }
        long a = review.getSourceMember().getId(), b = review.getDuplicateMember().getId();
        if (!DuplicateDetectionSnapshot.METHOD.equals(review.getDetectionMethod())
                || !snapshot.key(a, b).equals(review.getContextKey())) {
            return DuplicateReviewCurrentness.STALE_CONTEXT;
        }
        return reader.match(snapshot, a, b).isPresent() ? DuplicateReviewCurrentness.CURRENT
                : DuplicateReviewCurrentness.NOT_A_CANDIDATE;
    }
}

