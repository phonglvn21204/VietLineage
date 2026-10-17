package com.company.project.module.familytree.support;

import org.hibernate.exception.ConstraintViolationException;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Set;

public final class DuplicateReviewConstraints {
    private DuplicateReviewConstraints() {}

    public static boolean recognized(Throwable error) {
        Set<Throwable> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Throwable cause = error; cause != null && seen.add(cause); cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException constraint && constraint.getConstraintName() != null) {
                String name = constraint.getConstraintName().replace("\"", "").toLowerCase(Locale.ROOT);
                String state = constraint.getSQLState();
                if ("23505".equals(state) && "uk_duplicate_review_pair".equals(name)
                        || "23503".equals(state) && Set.of("fk_duplicate_review_tree",
                                "fk_duplicate_review_source_tree", "fk_duplicate_review_candidate_tree").contains(name)
                        || "23514".equals(state) && Set.of("ck_duplicate_review_origin",
                                "ck_duplicate_review_version", "ck_duplicate_review_mvp").contains(name)) {
                    return true;
                }
            }
        }
        return false;
    }
}
