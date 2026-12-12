package com.company.project.module.familytree.support.kinship;

import static org.assertj.core.api.Assertions.assertThat;

import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.model.FamilyGraphSnapshot.Edge;
import java.util.List;
import java.util.ArrayList;
import java.util.Map;
import org.junit.jupiter.api.Test;

class VietnamConsanguinityCheckerTest {
    private final VietnamConsanguinityChecker checker = new VietnamConsanguinityChecker();

    @Test
    void directBloodlineHasNoThreeGenerationCutoff() {
        var result = checker.assess(List.of(parent(1, 1, 2), parent(2, 2, 3),
                parent(3, 3, 4), parent(4, 4, 5)), 1L, 5L, false);
        assertThat(result.status()).isEqualTo("PROHIBITED_DIRECT_BLOOD");
        assertThat(result.toPath()).containsExactly(5L, 4L, 3L, 2L, 1L);
    }

    @Test
    void siblingsUncleNieceAndFirstCousinsAreProhibited() {
        var edges = List.of(parent(1, 1, 2), parent(2, 1, 3),
                parent(3, 2, 4), parent(4, 3, 5));
        assertThat(checker.assess(edges, 2L, 3L, false).status())
                .isEqualTo("PROHIBITED_THREE_GENERATIONS");
        assertThat(checker.assess(edges, 3L, 4L, false).status())
                .isEqualTo("PROHIBITED_THREE_GENERATIONS");
        assertThat(checker.assess(edges, 4L, 5L, false).status())
                .isEqualTo("PROHIBITED_THREE_GENERATIONS");
    }

    @Test
    void secondCousinsAndUnrelatedPeopleAreNotCertifiedAsAllowed() {
        var edges = List.of(parent(1, 1, 2), parent(2, 1, 3),
                parent(3, 2, 4), parent(4, 3, 5),
                parent(5, 4, 6), parent(6, 5, 7));
        assertThat(checker.assess(edges, 6L, 7L, false).status()).isEqualTo("UNDETERMINED");
        assertThat(checker.assess(edges, 6L, 99L, true).limitReached()).isTrue();
    }

    @Test
    void adoptiveParentDoesNotBecomeBiologicalProof() {
        var adoption = new Edge(1L, 0, 1L, 2L, RelationshipType.PARENT_CHILD,
                ParentageKind.ADOPTIVE, ParentRole.FATHER, null, null, null, null, null);
        assertThat(checker.assess(List.of(adoption), 1L, 2L, false).status())
                .isEqualTo("PROHIBITED_ADOPTIVE_PARENT");
    }

    @Test
    void recognizesListedInLawAndStepParentAndRequiresReviewForUnknownGenders() {
        var spouse = new Edge(2L, 0, 2L, 3L, RelationshipType.SPOUSE,
                null, null, null, "marriage", null, null, null);
        var edges = List.of(parent(1, 1, 2), spouse);
        assertThat(checker.assess(edges, Map.of(1L, Gender.MALE, 2L, Gender.MALE, 3L, Gender.FEMALE),
                1L, 3L, false).status()).isEqualTo("PROHIBITED_IN_LAW");
        assertThat(checker.assess(edges, 1L, 3L, false).status()).isEqualTo("REVIEW_REQUIRED_AFFINITY");
        var step = new Edge(3L, 0, 1L, 3L, RelationshipType.SPOUSE,
                null, null, null, "marriage", null, null, null);
        assertThat(checker.assess(List.of(parent(1, 1, 2), step),
                Map.of(1L, Gender.FEMALE, 3L, Gender.MALE), 2L, 3L, false).status())
                .isEqualTo("PROHIBITED_STEP_PARENT");
    }

    @Test
    void traversalLimitCannotBeReportedAsCompletedCheck() {
        var edges = new ArrayList<Edge>();
        for (int i = 1; i < 60; i++) {
            edges.add(parent(i, i, i + 1));
        }
        assertThat(checker.assess(edges, 1L, 60L, false).limitReached()).isTrue();
    }

    @Test
    void recordedSiblingAssertionWithoutParentPathsRequiresReview() {
        var assertion = new Edge(1L, 0, 1L, 2L, RelationshipType.SIBLING_ASSERTION,
                null, null, null, null, null, null, null);
        assertThat(checker.assess(List.of(assertion), 1L, 2L, false).status())
                .isEqualTo("REVIEW_REQUIRED_ASSERTION");
    }

    private Edge parent(long id, long parent, long child) {
        return new Edge(id, 0, parent, child, RelationshipType.PARENT_CHILD,
                ParentageKind.BIOLOGICAL, ParentRole.FATHER, null, null, null, null, null);
    }
}
