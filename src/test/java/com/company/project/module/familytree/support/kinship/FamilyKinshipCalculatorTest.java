package com.company.project.module.familytree.support.kinship;

import static org.assertj.core.api.Assertions.assertThat;

import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.KinshipPolicy;
import com.company.project.module.familytree.enums.LifeStatus;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.PartnershipState;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.model.FamilyGraphSnapshot;
import com.company.project.module.familytree.model.KinshipAnalysis;
import com.company.project.module.familytree.model.FamilyGraphSnapshot.Edge;
import com.company.project.module.familytree.model.FamilyGraphSnapshot.Node;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

class FamilyKinshipCalculatorTest {
    private final BloodKinshipCalculator blood = new BloodKinshipCalculator();
    private final FamilyKinshipCalculator family =
            new FamilyKinshipCalculator(new RelationshipTemporalEvaluator());
    private final Map<Long, Node> nodes = new LinkedHashMap<>();
    private final List<Edge> edges = new ArrayList<>();

    @Test
    void adoptionDoesNotCreateBloodParentAndIsQualifiedInFamily() {
        parent(1, 2, ParentageKind.ADOPTIVE, ParentRole.FATHER);
        assertThat(blood.calculate(graph(), 1L, 2L, 20, 5).relations()).isEmpty();
        var result = calculate(1, 2);
        assertThat(result.relations().get(0).toCallsFrom()).isEqualTo("cha nuôi");
        assertThat(result.relations().get(0).basis()).isEqualTo("ADOPTIVE");
        assertThat(result.relations().get(0).temporalState()).isEqualTo("POSSIBLY_ACTIVE");
    }

    @Test
    void guardianIsNotAutomaticallyAdoptiveOrBiologicalParent() {
        direct(1, 2, RelationshipType.GUARDIAN, PartnershipState.UNKNOWN);
        assertThat(blood.calculate(graph(), 1L, 2L, 20, 5).relations()).isEmpty();
        var r = calculate(1, 2).relations().get(0);
        assertThat(r.type()).isEqualTo("GUARDIAN");
        assertThat(r.toCallsFrom()).isEqualTo("người giám hộ");
    }

    @Test
    void parentSpouseDoesNotBecomeBiologicalParent() {
        parent(1, 3, ParentageKind.BIOLOGICAL, ParentRole.MOTHER);
        direct(1, 2, RelationshipType.SPOUSE, PartnershipState.ACTIVE);
        assertThat(blood.calculate(graph(), 2L, 3L, 20, 5).relations()).isEmpty();
        assertThat(calculate(3, 2).relations())
                .extracting(r -> r.fromCallsTo())
                .contains("phối ngẫu (chưa rõ giới tính) của mẹ");
    }

    @Test
    void daughterInLawAndParentOfSpouseUseCorrectDirection() {
        parent(1, 2, ParentageKind.BIOLOGICAL, ParentRole.MOTHER);
        direct(2, 3, RelationshipType.SPOUSE, PartnershipState.ACTIVE);
        nodes.put(2L, node(2, Gender.MALE));
        nodes.put(3L, node(3, Gender.FEMALE));
        var r = calculate(1, 3).relations().get(0);
        assertThat(r.fromCallsTo()).isEqualTo("con dâu");
        assertThat(r.toCallsFrom()).isEqualTo("mẹ của chồng");
        assertThat(calculate(3, 1).relations().get(0).fromCallsTo()).isEqualTo("mẹ của chồng");
    }

    @Test
    void historicalSpouseIsKeptButNotClaimedCurrent() {
        direct(1, 2, RelationshipType.SPOUSE, PartnershipState.DIVORCED);
        var r = calculate(1, 2).relations().get(0);
        assertThat(r.temporalState()).isEqualTo("HISTORICAL");
        assertThat(r.fromCallsTo()).contains("lịch sử");
        var past = family.calculate(graph(), 1L, 2L, LocalDate.of(1990, 1, 1), 20, 5);
        assertThat(past.relations().get(0).temporalState()).isEqualTo("POSSIBLY_ACTIVE");
    }

    @Test
    void bloodRelationAndSpousalShortcutAreSeparateLayers() {
        parent(1, 3, ParentageKind.BIOLOGICAL, ParentRole.FATHER);
        parent(1, 4, ParentageKind.BIOLOGICAL, ParentRole.FATHER);
        parent(3, 5, ParentageKind.BIOLOGICAL, ParentRole.FATHER);
        parent(4, 6, ParentageKind.BIOLOGICAL, ParentRole.FATHER);
        direct(5, 6, RelationshipType.PARTNER, PartnershipState.ACTIVE);
        assertThat(blood.calculate(graph(), 5L, 6L, 20, 5).relations().get(0).type())
                .isEqualTo("COUSINS");
        assertThat(calculate(5, 6).relations()).extracting(r -> r.type()).contains("PARTNERSHIP");
    }

    @Test
    void repeatedEpisodesRemainSeparateSourceRelationships() {
        direct(1, 2, RelationshipType.SPOUSE, PartnershipState.DIVORCED);
        direct(1, 2, RelationshipType.SPOUSE, PartnershipState.ACTIVE);
        var r = calculate(1, 2).relations();
        assertThat(r).hasSize(2);
        assertThat(r)
                .extracting(x -> x.temporalState())
                .contains("HISTORICAL", "DEFINITELY_ACTIVE");
    }

    @Test
    void affinityEpisodesKeepTemporalGroupsInEncounterOrder() {
        parent(1, 2, ParentageKind.BIOLOGICAL, ParentRole.MOTHER);
        direct(2, 3, RelationshipType.SPOUSE, PartnershipState.DIVORCED);
        direct(2, 3, RelationshipType.SPOUSE, PartnershipState.ACTIVE);

        var forward = calculate(1, 3);
        var reverse = calculate(3, 1);
        assertThat(forward.limited()).isFalse();
        assertThat(forward.relations()).extracting(r -> r.type())
                .containsExactly("AFFINITY", "AFFINITY");
        assertThat(forward.relations()).extracting(r -> r.temporalState())
                .containsExactly("HISTORICAL", "DEFINITELY_ACTIVE");
        assertThat(reverse.relations()).extracting(r -> r.temporalState())
                .containsExactly("HISTORICAL", "DEFINITELY_ACTIVE");
        for (int i = 0; i < forward.relations().size(); i++) {
            assertThat(reverse.relations().get(i).fromCallsTo())
                    .isEqualTo(forward.relations().get(i).toCallsFrom());
            assertThat(reverse.relations().get(i).toCallsFrom())
                    .isEqualTo(forward.relations().get(i).fromCallsTo());
        }
    }

    @Test
    void affinityExplanationLimitDoesNotExhaustSearch() {
        parent(1, 2, ParentageKind.BIOLOGICAL, ParentRole.MOTHER);
        direct(2, 3, RelationshipType.SPOUSE, PartnershipState.ACTIVE);
        direct(2, 3, RelationshipType.SPOUSE, PartnershipState.ACTIVE);

        var result = family.calculate(graph(), 1L, 3L, null, 20, 1);
        assertThat(result.limited()).isFalse();
        assertThat(result.relations()).hasSize(1);
        var relation = result.relations().get(0);
        assertThat(relation.explanationsTruncated()).isTrue();
        assertThat(relation.paths()).hasSize(1);
        assertThat(relation.paths().get(0).edgeIds()).containsExactly(1L, 2L);
    }

    @Test
    void grandchildSpouseHasSpecificGenderAndGrandparentSideInBothDirections() {
        parent(1, 2, ParentageKind.BIOLOGICAL, ParentRole.FATHER);
        parent(2, 3, ParentageKind.BIOLOGICAL, ParentRole.MOTHER);
        direct(3, 4, RelationshipType.SPOUSE, PartnershipState.ACTIVE);
        nodes.put(3L, node(3, Gender.MALE));
        nodes.put(4L, node(4, Gender.FEMALE));
        var forward = calculate(1, 4).relations().get(0);
        var reverse = calculate(4, 1).relations().get(0);
        assertThat(forward.fromCallsTo()).isEqualTo("cháu dâu");
        assertThat(forward.toCallsFrom()).isEqualTo("ông ngoại của chồng");
        assertThat(reverse.fromCallsTo()).isEqualTo(forward.toCallsFrom());
        assertThat(reverse.toCallsFrom()).isEqualTo(forward.fromCallsTo());
        nodes.put(3L, node(3, Gender.FEMALE));
        nodes.put(4L, node(4, Gender.MALE));
        assertThat(calculate(1, 4).relations().get(0).fromCallsTo()).isEqualTo("cháu rể");
        assertThat(calculate(1, 4).relations().get(0).toCallsFrom()).isEqualTo("ông ngoại của vợ");
        nodes.put(4L, node(4, Gender.UNKNOWN));
        assertThat(calculate(1, 4).relations().get(0).fromCallsTo())
                .isEqualTo("phối ngẫu (chưa rõ giới tính) của cháu");
    }

    @Test
    void siblingSpouseUsesRecordedOrderAndEachPersonsGender() {
        parent(1, 2, ParentageKind.BIOLOGICAL, ParentRole.FATHER);
        parent(1, 3, ParentageKind.BIOLOGICAL, ParentRole.FATHER);
        direct(3, 4, RelationshipType.SPOUSE, PartnershipState.ACTIVE);
        nodes.put(2L, node(2, Gender.FEMALE));
        nodes.put(3L, node(3, Gender.MALE));
        nodes.put(4L, node(4, Gender.FEMALE));
        var ordered = new FamilyGraphSnapshot(1L, 0, KinshipPolicy.PARENT_ORDER, nodes, edges,
                List.of(new FamilyGraphSnapshot.Order(1L, 3L, 2L)), false);
        var forward = family.calculate(ordered, 2L, 4L, null, 20, 5).relations().get(0);
        assertThat(forward.fromCallsTo()).isEqualTo("vợ của anh");
        assertThat(forward.toCallsFrom()).isEqualTo("em của chồng");
        var reverse = family.calculate(ordered, 4L, 2L, null, 20, 5).relations().get(0);
        assertThat(reverse.fromCallsTo()).isEqualTo(forward.toCallsFrom());
        assertThat(reverse.toCallsFrom()).isEqualTo(forward.fromCallsTo());
        assertThat(calculate(2, 4).relations().get(0).fromCallsTo()).contains("chưa rõ thứ bậc");
    }

    private void parent(long p, long c, ParentageKind kind, ParentRole role) {
        nodes.putIfAbsent(p, node(p, Gender.UNKNOWN));
        nodes.putIfAbsent(c, node(c, Gender.UNKNOWN));
        edges.add(
                new Edge(
                        (long) edges.size() + 1,
                        0,
                        p,
                        c,
                        RelationshipType.PARENT_CHILD,
                        kind,
                        role,
                        null,
                        kind == ParentageKind.BIOLOGICAL ? null : "episode",
                        null,
                        null,
                        null));
    }

    private void direct(long a, long b, RelationshipType type, PartnershipState state) {
        nodes.putIfAbsent(a, node(a, Gender.UNKNOWN));
        nodes.putIfAbsent(b, node(b, Gender.UNKNOWN));
        edges.add(
                new Edge(
                        (long) edges.size() + 1,
                        0,
                        a,
                        b,
                        type,
                        null,
                        null,
                        state,
                        "e" + edges.size(),
                        null,
                        null,
                        null));
    }

    private Node node(long id, Gender gender) {
        return new Node(
                id,
                "Test " + id,
                gender,
                LifeStatus.ALIVE,
                null,
                null,
                null,
                null,
                null,
                false,
                null);
    }

    private FamilyGraphSnapshot graph() {
        return new FamilyGraphSnapshot(
                1L, 0, KinshipPolicy.DESCRIPTIVE, nodes, edges, List.of(), false);
    }

    private KinshipAnalysis calculate(long a, long b) {
        return family.calculate(graph(), a, b, null, 20, 5);
    }
}
