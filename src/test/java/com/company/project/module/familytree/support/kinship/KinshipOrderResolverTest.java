package com.company.project.module.familytree.support.kinship;

import static org.assertj.core.api.Assertions.assertThat;

import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.KinshipPolicy;
import com.company.project.module.familytree.enums.LifeStatus;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.model.FamilyGraphSnapshot;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

class KinshipOrderResolverTest {
    private final KinshipOrderResolver resolver = new KinshipOrderResolver();

    @Test
    void assertionsStayWithinTheirParentGroupBeforeCombiningProofs() {
        FamilyGraphSnapshot graph =
                graph(
                        List.of(parent(1, 1, 3), parent(2, 1, 4), parent(3, 2, 3), parent(4, 2, 4)),
                        List.of(
                                new FamilyGraphSnapshot.Order(1L, 3L, 4L),
                                new FamilyGraphSnapshot.Order(2L, 4L, 3L)));

        RelativeOrder firstGroup = resolver.resolve(graph, 1L, 3L, 4L);
        RelativeOrder secondGroup = resolver.resolve(graph, 2L, 3L, 4L);

        assertThat(firstGroup).isEqualTo(RelativeOrder.OLDER);
        assertThat(secondGroup).isEqualTo(RelativeOrder.YOUNGER);
        assertThat(resolver.combine(List.of(firstGroup, secondGroup)))
                .isEqualTo(RelativeOrder.CONFLICT);
    }

    @Test
    void aFactWithoutBothChildEdgesInItsParentGroupDoesNotDetermineOrder() {
        FamilyGraphSnapshot graph =
                graph(
                        List.of(parent(1, 1, 3), parent(2, 2, 4)),
                        List.of(new FamilyGraphSnapshot.Order(1L, 3L, 4L)));

        assertThat(resolver.resolve(graph, 1L, 3L, 4L)).isEqualTo(RelativeOrder.UNKNOWN);
    }

    private FamilyGraphSnapshot graph(
            List<FamilyGraphSnapshot.Edge> edges, List<FamilyGraphSnapshot.Order> orders) {
        return new FamilyGraphSnapshot(
                1L,
                0,
                KinshipPolicy.PARENT_ORDER,
                Map.of(1L, node(1), 2L, node(2), 3L, node(3), 4L, node(4)),
                edges,
                orders,
                false);
    }

    private FamilyGraphSnapshot.Node node(long id) {
        return new FamilyGraphSnapshot.Node(
                id,
                "Test",
                Gender.UNKNOWN,
                LifeStatus.UNKNOWN,
                null,
                null,
                null,
                null,
                null,
                false,
                null);
    }

    private FamilyGraphSnapshot.Edge parent(long id, long parentId, long childId) {
        return new FamilyGraphSnapshot.Edge(
                id,
                0,
                parentId,
                childId,
                RelationshipType.PARENT_CHILD,
                ParentageKind.BIOLOGICAL,
                ParentRole.UNSPECIFIED,
                null,
                null,
                null,
                null,
                null);
    }
}
