package com.company.project.module.familytree.support.kinship;

import com.company.project.module.familytree.dto.response.KinshipResponse.Path;
import com.company.project.module.familytree.dto.response.KinshipResponse.Relation;
import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.KinshipPolicy;
import com.company.project.module.familytree.enums.LifeStatus;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.PartnershipState;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.model.FamilyGraphSnapshot;
import com.company.project.module.familytree.model.FamilyGraphSnapshot.Edge;
import com.company.project.module.familytree.model.FamilyGraphSnapshot.Node;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;

class KinshipProofBoundaryTest {
    private final KinshipProofReader reader = new KinshipProofReader(new KinshipOrderResolver());

    @ParameterizedTest
    @MethodSource("brokenAffinities")
    void incompleteOrContradictoryInLawProofCannotProduceARole(String defect, boolean reverse) {
        var nodes = nodes();
        Edge spouse = spouse(10, 1, 2);
        Edge parent = parent(11, 3, 2, ParentRole.FATHER);
        var edges = new ArrayList<>(List.of(spouse, parent));
        var members = reverse ? List.of(3L, 2L, 1L) : List.of(1L, 2L, 3L);
        var ids = reverse ? List.of(11L, 10L) : List.of(10L, 11L);
        String type = "AFFINITY", basis = "FAMILY_PATH";
        boolean noPath = false;
        switch (defect) {
            case "type" -> type = "ANCESTOR";
            case "basis" -> basis = "UNVERIFIED";
            case "no-path" -> noPath = true;
            case "short-members" -> members = List.of(1L, 3L);
            case "short-edges" -> ids = List.of(10L);
            case "missing-first" -> edges.remove(reverse ? 1 : 0);
            case "missing-second" -> edges.remove(reverse ? 0 : 1);
            case "start" -> members = List.of(99L, 2L, reverse ? 1L : 3L);
            case "end" -> members = List.of(reverse ? 3L : 1L, 2L, 99L);
            case "parent-node" -> nodes.remove(3L);
            case "spouse-node" -> nodes.remove(2L);
            case "child-node" -> nodes.remove(1L);
            case "parent-from" -> edges.set(1, parent(11, 99, 2, ParentRole.FATHER));
            case "parent-to" -> edges.set(1, parent(11, 3, 99, ParentRole.FATHER));
            case "spouse-from" -> edges.set(0, spouse(10, 99, 2));
            case "spouse-to" -> edges.set(0, spouse(10, 1, 99));
            case "spouse-reversed-from" -> edges.set(0, spouse(10, 99, 1));
            case "spouse-reversed-to" -> edges.set(0, spouse(10, 2, 99));
            case "parent-kind" -> edges.set(1, spouse(11, 3, 2));
            case "spouse-kind" -> edges.set(0, parent(10, 1, 2, ParentRole.FATHER));
            default -> throw new IllegalArgumentException(defect);
        }
        var path = new Path(null, members, List.of(), ids, null);
        var relation = Relation.builder().type(type).basis(basis).paths(noPath ? List.of() : List.of(path)).build();
        assertThat(reader.parentInLaw(graph(nodes, edges), reverse ? 3L : 1L, reverse ? 1L : 3L, relation)).isEmpty();
    }

    static Stream<Arguments> brokenAffinities() {
        return Stream.of("type", "basis", "no-path", "short-members", "short-edges", "missing-first", "missing-second",
                "start", "end", "parent-node", "spouse-node", "child-node", "parent-from", "parent-to",
                "spouse-from", "spouse-to", "spouse-reversed-from", "spouse-reversed-to", "parent-kind", "spouse-kind")
                .flatMap(defect -> Stream.of(Arguments.of(defect, false), Arguments.of(defect, true)));
    }

    @ParameterizedTest
    @CsvSource({"false,false", "true,false", "false,true", "true,true"})
    void validInLawProofResolvesTheSamePeopleInBothQueryAndPartnershipDirections(boolean reverse, boolean reverseSpouse) {
        var edges = List.of(spouse(10, reverseSpouse ? 2 : 1, reverseSpouse ? 1 : 2),
                parent(11, 3, 2, ParentRole.FATHER));
        var path = new Path(null, reverse ? List.of(3L, 2L, 1L) : List.of(1L, 2L, 3L), List.of(),
                reverse ? List.of(11L, 10L) : List.of(10L, 11L), null);
        var relation = Relation.builder().type("AFFINITY").basis("FAMILY_PATH").paths(List.of(path)).build();
        var result = reader.parentInLaw(graph(nodes(), edges), reverse ? 3L : 1L, reverse ? 1L : 3L, relation).orElseThrow();
        assertThat(result.childInLawId()).isEqualTo(1L);
        assertThat(result.spouseId()).isEqualTo(2L);
        assertThat(result.parentInLawId()).isEqualTo(3L);
        assertThat(result.parentGender()).isEqualTo(Gender.MALE);
        assertThat(result.spouseGender()).isEqualTo(Gender.MALE);
        assertThat(result.childInLawGender()).isEqualTo(Gender.FEMALE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ancestor", "from-length", "to-length", "from-start", "to-start", "from-end", "edge-count", "missing-edge", "wrong-kind", "wrong-parent", "wrong-child"})
    void ancestryRolesRequireACompleteDirectedParentProof(String defect) {
        var edges = new ArrayList<>(List.of(parent(10, 1, 2, ParentRole.FATHER), parent(11, 2, 3, ParentRole.MOTHER)));
        Long common = 1L;
        var fromMembers = List.of(3L, 2L, 1L);
        var toMembers = List.of(1L);
        var ids = List.of(11L, 10L);
        switch (defect) {
            case "ancestor" -> common = null;
            case "from-length" -> fromMembers = List.of(3L, 1L);
            case "to-length" -> toMembers = List.of(1L, 2L);
            case "from-start" -> fromMembers = List.of(99L, 2L, 1L);
            case "to-start" -> toMembers = List.of(99L);
            case "from-end" -> fromMembers = List.of(3L, 2L, 99L);
            case "edge-count" -> ids = List.of(11L);
            case "missing-edge" -> edges.remove(1);
            case "wrong-kind" -> edges.set(1, spouse(11, 2, 3));
            case "wrong-parent" -> edges.set(1, parent(11, 99, 3, ParentRole.MOTHER));
            case "wrong-child" -> edges.set(1, parent(11, 2, 99, ParentRole.MOTHER));
            default -> throw new IllegalArgumentException(defect);
        }
        var path = new Path(common, fromMembers, toMembers, ids, null);
        var relation = Relation.builder().type("ANCESTOR").fromUp(2).toUp(0).paths(List.of(path)).build();
        assertThat(reader.directLine(graph(ancestryNodes(), edges), 3L, 1L, relation)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(value = {"FATHER,MOTHER,FATHER,MOTHER", "NULL,MOTHER,UNSPECIFIED,MOTHER", "FATHER,NULL,FATHER,UNSPECIFIED"}, nullValues = "NULL")
    void ancestryDistinguishesTheSubjectsParentRoleFromTheAncestorsRole(ParentRole ancestor, ParentRole branch,
            ParentRole expectedAncestor, ParentRole expectedBranch) {
        var graph = graph(ancestryNodes(), List.of(parent(10, 1, 2, ancestor), parent(11, 2, 3, branch)));
        var path = new Path(1L, List.of(1L), List.of(3L, 2L, 1L), List.of(10L, 11L), null);
        var relation = Relation.builder().type("DESCENDANT").fromUp(0).toUp(2).paths(List.of(path)).build();
        var result = reader.directLine(graph, 1L, 3L, relation).orElseThrow();
        assertThat(result.branchRole()).isEqualTo(expectedBranch);
        assertThat(result.ancestorRole()).isEqualTo(expectedAncestor);
    }

    @Test
    void conflictingParentRolesAcrossValidProofsRemainUnspecified() {
        var nodes = ancestryNodes();
        nodes.put(4L, node(4, Gender.UNKNOWN));
        var edges = List.of(parent(10, 1, 2, ParentRole.FATHER), parent(11, 2, 3, ParentRole.MOTHER),
                parent(12, 1, 4, ParentRole.FATHER), parent(13, 4, 3, ParentRole.FATHER));
        var first = new Path(1L, List.of(1L), List.of(3L, 2L, 1L), List.of(10L, 11L), null);
        var second = new Path(1L, List.of(1L), List.of(3L, 4L, 1L), List.of(12L, 13L), null);
        var relation = Relation.builder().type("DESCENDANT").fromUp(0).toUp(2).paths(List.of(first, second)).build();
        var result = reader.directLine(graph(nodes, edges), 1L, 3L, relation).orElseThrow();
        assertThat(result.branchRole()).isEqualTo(ParentRole.UNSPECIFIED);
        assertThat(result.ancestorRole()).isEqualTo(ParentRole.FATHER);
    }

    @Test
    void noExplanationDoesNotInventDirectOrAffinalRoles() {
        var relation = Relation.builder().type("ANCESTOR").fromUp(2).toUp(0).paths(List.of()).build();
        var graph = graph(nodes(), List.of());
        assertThat(reader.directLine(graph, 3L, 1L, relation)).isEmpty();
        assertThat(reader.parentSiblingSpouse(graph, 3L, 1L, relation)).isEmpty();
    }

    @ParameterizedTest
    @MethodSource("brokenAffinalEdges")
    void aParentSiblingSpouseProofNeedsEveryDirectedParentAndMarriageEdge(int index, String defect) {
        var edges = new ArrayList<>(affinalEdges(false));
        Edge original = edges.get(index);
        if (defect.equals("missing")) {
            edges.remove(index);
        } else {
            edges.set(index, new Edge(original.id(), 0,
                    defect.equals("from") ? 99L : original.fromMemberId(),
                    defect.equals("to") ? 99L : original.toMemberId(),
                    defect.equals("kind") ? RelationshipType.ANCESTOR_ASSERTION : original.type(),
                    original.kind(), original.role(), original.partnershipState(), original.episode(), null, null, null));
        }
        var byId = new HashMap<Long, Edge>();
        edges.forEach(edge -> byId.put(edge.id(), edge));
        var proof = new Path(3L, List.of(1L, 2L, 3L, 4L, 5L), List.of(), List.of(10L, 11L, 12L, 13L), null);
        assertThat(AffinalPath.fromExplanation(proof, byId, 1L, 5L)).isEmpty();
    }

    static Stream<Arguments> brokenAffinalEdges() {
        return Stream.of(0, 1, 2, 3).flatMap(index -> Stream.of("missing", "kind", "from", "to")
                .map(defect -> Arguments.of(index, defect)));
    }

    @ParameterizedTest
    @CsvSource({"false,false", "true,false", "false,true", "true,true"})
    void completeAffinalProofNormalizesQueryAndMarriageDirection(boolean reverseQuery, boolean reverseSpouse) {
        var byId = new HashMap<Long, Edge>();
        affinalEdges(reverseSpouse).forEach(edge -> byId.put(edge.id(), edge));
        var proof = new Path(3L, reverseQuery ? List.of(5L, 4L, 3L, 2L, 1L) : List.of(1L, 2L, 3L, 4L, 5L),
                List.of(), reverseQuery ? List.of(13L, 12L, 11L, 10L) : List.of(10L, 11L, 12L, 13L), null);
        var result = AffinalPath.fromExplanation(proof, byId, reverseQuery ? 5L : 1L, reverseQuery ? 1L : 5L).orElseThrow();
        assertThat(result.subjectId()).isEqualTo(1L);
        assertThat(result.referenceParentId()).isEqualTo(2L);
        assertThat(result.commonAncestorId()).isEqualTo(3L);
        assertThat(result.parentSiblingId()).isEqualTo(4L);
        assertThat(result.spouseId()).isEqualTo(5L);
        assertThat(result.parentRole()).isEqualTo(ParentRole.MOTHER);
        assertThat(result.basis()).isEqualTo("BIOLOGICAL");
    }

    private List<Edge> affinalEdges(boolean reverseSpouse) {
        return List.of(parent(10, 2, 1, ParentRole.MOTHER), parent(11, 3, 2, ParentRole.FATHER),
                parent(12, 3, 4, ParentRole.FATHER), spouse(13, reverseSpouse ? 5 : 4, reverseSpouse ? 4 : 5));
    }

    private Map<Long, Node> nodes() {
        return new HashMap<>(Map.of(1L, node(1, Gender.FEMALE), 2L, node(2, Gender.MALE), 3L, node(3, Gender.MALE)));
    }

    private Map<Long, Node> ancestryNodes() {
        return new HashMap<>(Map.of(1L, node(1, Gender.UNKNOWN), 2L, node(2, Gender.UNKNOWN), 3L, node(3, Gender.UNKNOWN)));
    }

    private Node node(long id, Gender gender) {
        return new Node(id, "Synthetic " + id, gender, LifeStatus.UNKNOWN, null, null, null, null, null, false, null);
    }

    private Edge parent(long id, long from, long to, ParentRole role) {
        return new Edge(id, 0, from, to, RelationshipType.PARENT_CHILD, ParentageKind.BIOLOGICAL,
                role, null, null, null, null, null);
    }

    private Edge spouse(long id, long from, long to) {
        return new Edge(id, 0, from, to, RelationshipType.SPOUSE, null, null, PartnershipState.ACTIVE,
                "synthetic", null, null, null);
    }

    private FamilyGraphSnapshot graph(Map<Long, Node> nodes, List<Edge> edges) {
        return new FamilyGraphSnapshot(1L, 0, KinshipPolicy.PARENT_ORDER, nodes, edges, List.of(), false);
    }
}
