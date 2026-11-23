package com.company.project.module.familytree.support.kinship;

import static org.assertj.core.api.Assertions.assertThat;

import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.KinshipPolicy;
import com.company.project.module.familytree.enums.LifeStatus;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.model.FamilyGraphSnapshot;
import com.company.project.module.familytree.model.KinshipAnalysis;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

class BloodKinshipCalculatorTest {
    private final BloodKinshipCalculator calculator = new BloodKinshipCalculator();
    private final Map<Long, FamilyGraphSnapshot.Node> nodes = new LinkedHashMap<>();
    private final List<FamilyGraphSnapshot.Edge> edges = new ArrayList<>();

    @Test
    void identityNeedsNoAncestryAndIsDirectional() {
        node(1);
        var a = calculate(1, 1);
        assertThat(a.relations().get(0).type()).isEqualTo("SAME_PERSON");
    }

    @Test
    void directParentUsesRoleIndependentlyOfGender() {
        parent(1, 2, ParentRole.FATHER);
        var r = calculate(1, 2).relations().get(0);
        assertThat(r.type()).isEqualTo("PARENT");
        assertThat(r.fromCallsTo()).isEqualTo("con");
        assertThat(r.toCallsFrom()).isEqualTo("cha");
        r = calculate(2, 1).relations().get(0);
        assertThat(r.type()).isEqualTo("CHILD");
        assertThat(r.fromCallsTo()).isEqualTo("cha");
    }

    @Test
    void grandparentShowsMaternalSide() {
        parent(1, 2, ParentRole.FATHER);
        parent(2, 3, ParentRole.MOTHER);
        var r = calculate(3, 1).relations().get(0);
        assertThat(r.fromCallsTo()).isEqualTo("ông ngoại");
        assertThat(r.fromSide()).isEqualTo("MATERNAL");
    }

    @Test
    void fullSiblingsDeduplicateCommonFatherAndMother() {
        siblings();
        var result = calculate(3, 4);
        assertThat(result.relations()).hasSize(1);
        assertThat(result.relations().get(0).type()).isEqualTo("FULL_SIBLINGS");
        assertThat(result.relations().get(0).commonAncestorIds()).containsExactly(1L, 2L);
    }

    @Test
    void knownDifferentMothersAllowHalfSiblingConclusion() {
        parent(1, 3, ParentRole.FATHER);
        parent(1, 4, ParentRole.FATHER);
        parent(2, 3, ParentRole.MOTHER);
        parent(5, 4, ParentRole.MOTHER);
        assertThat(calculate(3, 4).relations().get(0).type()).isEqualTo("HALF_SIBLINGS");
    }

    @Test
    void missingOtherParentDoesNotBecomeHalfOrFullSibling() {
        parent(1, 3, ParentRole.FATHER);
        parent(1, 4, ParentRole.FATHER);
        parent(2, 3, ParentRole.MOTHER);
        var r = calculate(3, 4).relations().get(0);
        assertThat(r.type()).isEqualTo("SHARED_PARENT");
        assertThat(r.missingFacts()).contains("OTHER_PARENT_NOT_AVAILABLE");
    }

    @Test
    void uncleCanBeYoungerThanNephewWithoutChangingGeneration() {
        siblings();
        parent(3, 5, ParentRole.FATHER);
        for (long id : new long[] {4L, 5L}) {
            int year = id == 4L ? 2000 : 1990;
            var d = LocalDate.of(year, 1, 1);
            nodes.put(
                    id,
                    new FamilyGraphSnapshot.Node(
                            id,
                            "Test " + id,
                            Gender.MALE,
                            LifeStatus.UNKNOWN,
                            year,
                            d,
                            d,
                            null,
                            null,
                            false,
                            null));
        }
        var r = calculate(4, 5).relations().get(0);
        assertThat(r.type()).isEqualTo("UNCLE_AUNT");
        assertThat(r.fromCallsTo()).isEqualTo("cháu");
        assertThat(r.toCallsFrom()).isEqualTo("người cùng thế hệ (chưa rõ thứ bậc) của cha");
        assertThat(calculate(5, 4).relations().get(0).type()).isEqualTo("NEPHEW_NIECE");
    }

    @Test
    void cousinsShareOneStructuralRelationThroughTwoGrandparents() {
        cousins();
        var relations = calculate(5, 6).relations();
        assertThat(relations).hasSize(1);
        var r = relations.get(0);
        assertThat(r.type()).isEqualTo("COUSINS");
        assertThat(r.cousinDegree()).isEqualTo(1);
        assertThat(r.removed()).isZero();
        assertThat(r.commonAncestorIds()).containsExactly(1L, 2L);
    }

    @Test
    void cousinRemovedKeepsDifferentAncestorDistances() {
        cousins();
        parent(6, 7, ParentRole.FATHER);
        var r = calculate(5, 7).relations().get(0);
        assertThat(r.fromUp()).isEqualTo(2);
        assertThat(r.toUp()).isEqualTo(3);
        assertThat(r.cousinDegree()).isEqualTo(1);
        assertThat(r.removed()).isEqualTo(1);
    }

    @Test
    void independentMaternalAndPaternalCousinRelationsArePreserved() {
        cousins();
        parent(8, 10, ParentRole.FATHER);
        parent(8, 11, ParentRole.FATHER);
        parent(9, 10, ParentRole.MOTHER);
        parent(9, 11, ParentRole.MOTHER);
        parent(10, 5, ParentRole.MOTHER);
        parent(11, 6, ParentRole.MOTHER);
        var result = calculate(5, 6);
        assertThat(result.relations()).hasSize(2);
        assertThat(result.limited()).isFalse();
    }

    @Test
    void pedigreeCollapsePreservesMoreThanOnePathWithoutCallingItCycle() {
        siblings();
        parent(3, 5, ParentRole.FATHER);
        parent(4, 5, ParentRole.MOTHER);
        parent(3, 6, ParentRole.FATHER);
        var result = calculate(5, 6);
        assertThat(result.limited()).isFalse();
        assertThat(result.relations())
                .extracting(r -> r.type())
                .contains("SHARED_PARENT", "COUSINS");
    }

    @Test
    void adoptionShortcutNeverReplacesBloodCousinRelationship() {
        cousins();
        edges.add(
                new FamilyGraphSnapshot.Edge(
                        100L,
                        0L,
                        5L,
                        6L,
                        RelationshipType.PARENT_CHILD,
                        ParentageKind.ADOPTIVE,
                        ParentRole.FATHER,
                        null,
                        null,
                        null,
                        null,
                        null));
        assertThat(calculate(5, 6).relations())
                .extracting(r -> r.type())
                .containsExactly("COUSINS");
    }

    @Test
    void sameSurnameWithoutSourcesIsUndetermined() {
        node(1);
        node(2);
        assertThat(calculate(1, 2).relations()).isEmpty();
    }

    @Test
    void directAssertionDoesNotInventParentsOrCommonAncestor() {
        assertion(1, 2, RelationshipType.SIBLING_ASSERTION);
        var r = calculate(1, 2).relations().get(0);
        assertThat(r.basis()).isEqualTo("ASSERTION");
        assertThat(r.commonAncestorIds()).isEmpty();
        assertThat(r.paths().get(0).commonAncestorId()).isNull();
        assertThat(r.fromUp()).isNull();
    }

    @Test
    void assertionConflictingWithParentGraphIsAmbiguous() {
        parent(1, 2, ParentRole.FATHER);
        assertion(1, 2, RelationshipType.SIBLING_ASSERTION);
        var result = calculate(1, 2);
        assertThat(result.conflictingAssertion()).isTrue();
        assertThat(result.relations()).hasSize(2);
    }

    @ParameterizedTest
    @MethodSource("ancestorAssertionCases")
    void ancestorAssertionMatchesStructuralDistanceInBothDirections(
            Integer generations, boolean expectedConflict) {
        parent(1, 2, ParentRole.FATHER);
        parent(2, 3, ParentRole.FATHER);
        assertion(1, 3, RelationshipType.ANCESTOR_ASSERTION, generations);

        var forward = calculate(1, 3);
        var reverse = calculate(3, 1);
        assertThat(forward.conflictingAssertion()).isEqualTo(expectedConflict);
        assertThat(reverse.conflictingAssertion()).isEqualTo(expectedConflict);
        assertThat(forward.relations()).extracting(r -> r.type())
                .containsExactly("ANCESTOR", "ASSERTED_ANCESTOR");
        assertThat(reverse.relations()).extracting(r -> r.type())
                .containsExactly("DESCENDANT", "ASSERTED_DESCENDANT");
        assertThat(forward.relations().get(1).commonAncestorIds()).isEmpty();
        assertThat(reverse.relations().get(1).commonAncestorIds()).isEmpty();
    }

    static Stream<Arguments> ancestorAssertionCases() {
        return Stream.of(
                Arguments.of(null, false),
                Arguments.of(2, false),
                Arguments.of(1, true),
                Arguments.of(3, true));
    }

    @Test
    void depthCutoffNeverClaimsNoRelationship() {
        cousins();
        var result = calculator.calculate(graph(), 5L, 6L, 1, 5);
        assertThat(result.limited()).isTrue();
        assertThat(result.relations()).isEmpty();
    }

    @Test
    void limitingExplanationsKeepsStructuralRelationAndFlagsTruncation() {
        cousins();
        var result = calculator.calculate(graph(), 5L, 6L, 20, 1);
        assertThat(result.limited()).isFalse();
        assertThat(result.relations().get(0).paths()).hasSize(1);
        assertThat(result.relations().get(0).explanationsTruncated()).isTrue();
        assertThat(result.relations().get(0).commonAncestorIds()).hasSize(2);
    }

    private void siblings() {
        parent(1, 3, ParentRole.FATHER);
        parent(1, 4, ParentRole.FATHER);
        parent(2, 3, ParentRole.MOTHER);
        parent(2, 4, ParentRole.MOTHER);
    }

    private void cousins() {
        siblings();
        parent(3, 5, ParentRole.FATHER);
        parent(4, 6, ParentRole.FATHER);
    }

    private void parent(long p, long c, ParentRole role) {
        node(p);
        node(c);
        edges.add(
                new FamilyGraphSnapshot.Edge(
                        (long) edges.size() + 1,
                        0L,
                        p,
                        c,
                        RelationshipType.PARENT_CHILD,
                        ParentageKind.BIOLOGICAL,
                        role,
                        null,
                        null,
                        null,
                        null,
                        null));
    }

    private void assertion(long a, long b, RelationshipType type) {
        assertion(a, b, type, null);
    }

    private void assertion(long a, long b, RelationshipType type, Integer generations) {
        node(a);
        node(b);
        edges.add(
                new FamilyGraphSnapshot.Edge(
                        (long) edges.size() + 1,
                        0L,
                        a,
                        b,
                        type,
                        ParentageKind.BIOLOGICAL,
                        null,
                        null,
                        null,
                        generations,
                        null,
                        null));
    }

    private void node(long id) {
        nodes.putIfAbsent(
                id,
                new FamilyGraphSnapshot.Node(
                        id,
                        "Nguyễn " + id,
                        Gender.UNKNOWN,
                        LifeStatus.UNKNOWN,
                        null,
                        null,
                        null,
                        null,
                        null,
                        false,
                        null));
    }

    private FamilyGraphSnapshot graph() {
        return new FamilyGraphSnapshot(
                1L, 0L, KinshipPolicy.DESCRIPTIVE, nodes, edges, List.of(), false);
    }

    private KinshipAnalysis calculate(long a, long b) {
        return calculator.calculate(graph(), a, b, 20, 5);
    }
}
