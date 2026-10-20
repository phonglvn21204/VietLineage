package com.company.project.module.familytree.support;

import static org.assertj.core.api.Assertions.assertThat;

import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import java.sql.SQLException;

class DuplicateReviewConstraintsTest {
    @Test
    void exactNamedConstraintAndMatchingSqlStateAreBothRequired() {
        assertThat(known("23505", "uk_duplicate_review_pair")).isTrue();
        assertThat(known("23503", "fk_duplicate_review_candidate_tree")).isTrue();
        assertThat(known("23514", "ck_duplicate_review_mvp")).isTrue();
        assertThat(known("23514", "uk_duplicate_review_pair")).isFalse();
        assertThat(known("23505", "other_uk_duplicate_review_pair_suffix")).isFalse();
        assertThat(known("23503", "other_fk")).isFalse();
        assertThat(DuplicateReviewConstraints.recognized(
                new SQLException("uk_duplicate_review_pair", "23505"))).isFalse();
        assertThat(DuplicateReviewConstraints.recognized(new RuntimeException("duplicate review"))).isFalse();
    }

    private boolean known(String state, String name) {
        return DuplicateReviewConstraints.recognized(new RuntimeException(
                new ConstraintViolationException("Synthetic", new SQLException("Synthetic", state), name)));
    }
}
