package com.company.project.module.familytree.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.company.project.module.familytree.DuplicateReviewFixture;
import com.company.project.module.familytree.DuplicateReviewPostgresGuard;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.postgresql.util.PSQLException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import javax.sql.DataSource;

@Tag("postgres-concurrency")
class DuplicateReviewPostgresConstraintTest extends DuplicateReviewFixture {
    @Autowired DataSource source;

    @DynamicPropertySource
    static void ownedConfiguration(DynamicPropertyRegistry ignored) {
        DuplicateReviewPostgresGuard.configuration();
    }

    @BeforeEach
    void ownedDatabase() throws Exception {
        DuplicateReviewPostgresGuard.database(source);
    }

    @Test
    void uniqueCanonicalPairIsEnforcedWithoutAnyJavaPrecheck() throws Exception {
        long id = decide("DISMISS", 201).path("id").asLong();
        String columns = "created_at,updated_at,source_member_id,duplicate_member_id,reviewer_id,status,"
                + "record_origin,family_tree_id,version,observed_tree_version,observed_source_version,"
                + "observed_duplicate_version,detection_method,context_key,reviewed_at";
        rejected("insert into duplicate_suggestions(" + columns + ") select " + columns
                + " from duplicate_suggestions where id=" + id, "23505", "uk_duplicate_review_pair");
        assertThat(reviewCount()).isEqualTo(1);
        assertThat(auditCount()).isEqualTo(1);
    }

    @ParameterizedTest
    @CsvSource({"version=-1,ck_duplicate_review_version", "source_member_id=duplicate_member_id,ck_duplicate_review_mvp",
            "family_tree_id=NULL,ck_duplicate_review_mvp", "observed_source_version=NULL,ck_duplicate_review_mvp",
            "reviewer_id=NULL,ck_duplicate_review_mvp", "status=NULL,ck_duplicate_review_mvp",
            "status='MERGED',ck_duplicate_review_mvp", "context_key='bad',ck_duplicate_review_mvp",
            "confidence_score=0.9,ck_duplicate_review_mvp", "note='Synthetic-private',ck_duplicate_review_mvp"})
    void malformedMvpRowsAreRejectedByNamedDatabaseChecks(String change, String constraint) throws Exception {
        long id = decide("DISMISS", 201).path("id").asLong();
        rejected("update duplicate_suggestions set " + change + " where id=" + id, "23514", constraint);
        assertThat(reviews.findById(id).orElseThrow().getVersion()).isZero();
        assertThat(reviewCount()).isEqualTo(1);
    }

    @Test
    void compositeForeignKeyRejectsCrossTreeAndEveryReferenceRestrictsDelete() throws Exception {
        long id = decide("CONFIRM", 201).path("id").asLong();
        var foreign = newMember(newTree(newClan(newUser())), "Synthetic foreign");
        rejected("update duplicate_suggestions set duplicate_member_id=" + foreign.getId() + " where id=" + id,
                "23503", "fk_duplicate_review_candidate_tree");
        Throwable deletion = catchThrowable(() -> jdbc.update("delete from family_members where id=?", candidate.getId()));
        assertThat(root(deletion).getSQLState()).isEqualTo("23503");
        assertThat(jdbc.queryForObject("select count(*) from pg_constraint where conrelid='duplicate_suggestions'::regclass "
                + "and contype='f' and confdeltype='c'", Long.class)).isZero();
        assertThat(members.existsById(candidate.getId())).isTrue();
        assertThat(reviewCount()).isEqualTo(1);
    }

    private void rejected(String sql, String state, String constraint) {
        PSQLException error = root(catchThrowable(() -> jdbc.execute(sql)));
        assertThat(error.getSQLState()).isEqualTo(state);
        assertThat(error.getServerErrorMessage().getConstraint()).isEqualTo(constraint);
    }

    private PSQLException root(Throwable error) {
        assertThat(error).isNotNull();
        while (error.getCause() != null) {
            error = error.getCause();
        }
        assertThat(error).isInstanceOf(PSQLException.class);
        return (PSQLException) error;
    }
}

