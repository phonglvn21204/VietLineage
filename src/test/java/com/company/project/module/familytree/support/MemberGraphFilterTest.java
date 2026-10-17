package com.company.project.module.familytree.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.company.project.module.familytree.dto.request.MemberSearchRequest;
import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.GraphDirection;
import com.company.project.module.familytree.enums.KinshipPolicy;
import com.company.project.module.familytree.enums.LifeStatus;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.model.FamilyGraphSnapshot;
import com.company.project.module.familytree.support.kinship.BloodKinshipCalculator;
import com.company.project.module.familytree.support.kinship.FamilyKinshipCalculator;
import com.company.project.module.familytree.support.kinship.RelationshipTemporalEvaluator;
import com.company.project.module.familytree.model.FamilyGraphSnapshot.Edge;
import com.company.project.module.familytree.model.FamilyGraphSnapshot.Node;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

class MemberGraphFilterTest {
    private final RelationshipTemporalEvaluator temporal = new RelationshipTemporalEvaluator();
    private final BloodKinshipCalculator blood = new BloodKinshipCalculator();
    private final MemberGraphFilter filter =
            new MemberGraphFilter(blood, new FamilyKinshipCalculator(temporal), temporal);
    private final Map<Long, Node> nodes = new LinkedHashMap<>();
    private final List<Edge> edges = new ArrayList<>();

    @Test
    void directionAndRootFiltersIntersectWithoutLosingGenerationDistances() {
        addNodes(5);
        parent(1, 2);
        parent(1, 3);
        parent(2, 4);
        parent(3, 5);
        parent(5, 4);
        MemberSearchRequest request = new MemberSearchRequest();
        request.setReferenceMemberId(2L);
        request.setDirection(GraphDirection.DESCENDANTS);
        request.setRootMemberId(1L);
        request.setGenerationFrom(3);
        request.setGenerationTo(3);

        var result = filter.apply(graph(), request);
        assertThat(result.ids()).containsExactly(4L);
        assertThat(result.distances().get(4L)).containsExactly(2, 3);
        assertThat(result.limited()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(ints = {1000, 1001})
    void candidateBudgetReportsIncompleteSearchEvenWhenNoRelationMatches(int nodeCount) {
        addNodes(nodeCount);
        MemberSearchRequest request = new MemberSearchRequest();
        request.setReferenceMemberId(1L);
        request.setRelationType("COUSINS");

        var result = filter.apply(graph(), request);
        assertThat(result.ids()).isEmpty();
        assertThat(result.limited()).isEqualTo(nodeCount > 1000);
    }

    @Test
    void walkBudgetCountsMemberDepthPairsAndStopsAtFortyThousandStates() {
        addNodes(3000);
        for (long id = 2; id <= 3000; id++) {
            parent(1, id);
            if (id < 3000) {
                parent(id, id + 1);
            }
        }
        MemberSearchRequest request = new MemberSearchRequest();
        request.setRootMemberId(1L);
        request.setMaxDepth(40);

        var result = filter.apply(graph(), request);
        assertThat(result.limited()).isTrue();
        assertThat(result.distances().values().stream().mapToInt(List::size).sum())
                .isEqualTo(40_000);
        assertThat(result.distances().get(3L)).contains(1, 2);
    }

    private void addNodes(int count) {
        for (long id = 1; id <= count; id++) {
            nodes.put(id, new Node(id, "Test " + id, Gender.UNKNOWN, LifeStatus.UNKNOWN,
                    null, null, null, null, null, false, null));
        }
    }

    private void parent(long parentId, long childId) {
        edges.add(new Edge((long) edges.size() + 1, 0, parentId, childId,
                RelationshipType.PARENT_CHILD, ParentageKind.BIOLOGICAL, ParentRole.UNSPECIFIED,
                null, null, null, null, null));
    }

    private FamilyGraphSnapshot graph() {
        return new FamilyGraphSnapshot(1L, 0, KinshipPolicy.DESCRIPTIVE, nodes, edges, List.of(), false);
    }
}
