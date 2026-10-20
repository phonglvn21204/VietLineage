package com.company.project.module.moderation.support;

import com.company.project.module.moderation.enums.ReportProvenance;

import java.util.Collection;

/** Pure context rule only; it does not authenticate a caller or certify source coverage. */
public final class ReportReviewEligibility {
    private ReportReviewEligibility() {
    }

    public static boolean independent(Long reviewerId, Long currentOwnerId, Long reporterId,
            ReportProvenance provenance, Collection<Long> conflictingActors) {
        return reviewerId != null && reviewerId > 0 && reviewerId.equals(currentOwnerId)
                && reporterId != null && reporterId > 0 && !reviewerId.equals(reporterId)
                && provenance == ReportProvenance.SUFFICIENT && conflictingActors != null
                && conflictingActors.size() <= ReportPages.MAX_CONTEXT_ACTORS
                && conflictingActors.stream().allMatch(id -> id != null && id > 0)
                && !conflictingActors.contains(reviewerId);
    }

    public static boolean mayConclude(Long reviewerId, Long startedById, Long currentOwnerId, Long reporterId,
            ReportProvenance provenance, Collection<Long> conflictingActors) {
        return reviewerId != null && reviewerId.equals(startedById)
                && independent(reviewerId, currentOwnerId, reporterId, provenance, conflictingActors);
    }
}
