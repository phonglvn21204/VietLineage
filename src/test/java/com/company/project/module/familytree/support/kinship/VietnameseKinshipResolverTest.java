package com.company.project.module.familytree.support.kinship;

import static org.assertj.core.api.Assertions.assertThat;

import com.company.project.module.familytree.dto.response.KinshipResponse;
import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.KinshipPolicy;
import com.company.project.module.familytree.enums.LifeStatus;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.model.FamilyGraphSnapshot;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

class VietnameseKinshipResolverTest {
    private final VietnameseKinshipResolver resolver =
            new VietnameseKinshipResolver(new KinshipOrderResolver());
    private final Map<Long, FamilyGraphSnapshot.Node> nodes = new LinkedHashMap<>();
    private final List<FamilyGraphSnapshot.Edge> edges = new ArrayList<>();
    private final List<FamilyGraphSnapshot.Order> orders = new ArrayList<>();
    private KinshipPolicy policy = KinshipPolicy.PARENT_ORDER;

    @Test
    void youngerUncleRemainsUncleEvenWhenNephewOlder() {
        family();
        birth(3, 1970);
        birth(4, 2000);
        birth(5, 1990);
        var r = resolve(5, 4);
        assertThat(r.fromCallsTo()).isEqualTo("chú (em của cha)");
        assertThat(r.toCallsFrom()).isEqualTo("cháu");
    }

    @Test
    void maternalYoungerSisterIsDi() {
        parent(1, 3, ParentRole.FATHER);
        parent(1, 4, ParentRole.FATHER);
        parent(3, 5, ParentRole.MOTHER);
        gender(4, Gender.FEMALE);
        orders.add(new FamilyGraphSnapshot.Order(1L, 3L, 4L));
        assertThat(resolve(5, 4).fromCallsTo()).isEqualTo("dì (em của mẹ)");
    }

    @Test
    void descriptivePolicyUsesMeaningInsteadOfRegionalTitle() {
        family();
        policy = KinshipPolicy.DESCRIPTIVE;
        orders.add(new FamilyGraphSnapshot.Order(1L, 3L, 4L));
        assertThat(resolve(5, 4).fromCallsTo()).isEqualTo("em của cha");
    }

    @Test
    void cousinsUseParentOrderEvenWhenTheirAgesOpposite() {
        family();
        parent(4, 6, ParentRole.FATHER);
        orders.add(new FamilyGraphSnapshot.Order(1L, 3L, 4L));
        birth(5, 2010);
        birth(6, 1990);
        assertThat(resolve(5, 6).fromCallsTo()).isEqualTo("em họ");
        assertThat(resolve(6, 5).fromCallsTo()).isEqualTo("anh họ");
    }

    @Test
    void cousinAgeOrderOnlyWhenSelected() {
        family();
        parent(4, 6, ParentRole.FATHER);
        policy = KinshipPolicy.AGE_ORDER;
        birth(5, 2010);
        birth(6, 1990);
        assertThat(resolve(5, 6).fromCallsTo()).isEqualTo("anh họ");
    }

    @Test
    void identicalDatesAndUnknownGenderDoNotInventOrder() {
        family();
        birth(3, 1970);
        birth(4, 1970);
        gender(4, Gender.UNKNOWN);
        assertThat(resolve(3, 4).missingFacts()).contains("SIBLING_ORDER_UNAVAILABLE");
    }

    @Test
    void conflictingSourceAndDateStayDescriptive() {
        family();
        birth(3, 1970);
        birth(4, 1980);
        orders.add(new FamilyGraphSnapshot.Order(1L, 4L, 3L));
        assertThat(resolve(5, 4).missingFacts()).contains("ORDER_CONFLICT");
        assertThat(resolve(5, 4).fromCallsTo()).isEqualTo("người cùng thế hệ (chưa rõ thứ bậc) của cha");
    }

    @Test
    void transitiveOrdersWithinParentGroupAreUsed() {
        family();
        parent(1, 7, ParentRole.FATHER);
        orders.add(new FamilyGraphSnapshot.Order(1L, 3L, 7L));
        orders.add(new FamilyGraphSnapshot.Order(1L, 7L, 4L));
        assertThat(resolve(5, 4).fromCallsTo()).isEqualTo("chú (em của cha)");
    }

    private void family() {
        parent(1, 3, ParentRole.FATHER);
        parent(1, 4, ParentRole.FATHER);
        parent(3, 5, ParentRole.FATHER);
    }

    private KinshipResponse.Relation resolve(long a, long b) {
        var g = new FamilyGraphSnapshot(1L, 0, policy, nodes, edges, orders, false);
        return resolver.resolve(
                g,
                a,
                b,
                new BloodKinshipCalculator().calculate(g, a, b, 20, 20).relations().get(0));
    }

    private void parent(long a, long b, ParentRole role) {
        node(a);
        node(b);
        edges.add(
                new FamilyGraphSnapshot.Edge(
                        (long) edges.size() + 1,
                        0,
                        a,
                        b,
                        RelationshipType.PARENT_CHILD,
                        ParentageKind.BIOLOGICAL,
                        role,
                        null,
                        null,
                        null,
                        null,
                        null));
    }

    private void node(long id) {
        nodes.putIfAbsent(
                id,
                new FamilyGraphSnapshot.Node(
                        id,
                        "Test",
                        Gender.MALE,
                        LifeStatus.UNKNOWN,
                        null,
                        null,
                        null,
                        null,
                        null,
                        false,
                        null));
    }

    private void birth(long id, int year) {
        var d = LocalDate.of(year, 1, 1);
        nodes.put(
                id,
                new FamilyGraphSnapshot.Node(
                        id,
                        "Test",
                        nodes.get(id).gender(),
                        LifeStatus.UNKNOWN,
                        year,
                        d,
                        d,
                        null,
                        null,
                        false,
                        null));
    }

    private void gender(long id, Gender gender) {
        nodes.put(
                id,
                new FamilyGraphSnapshot.Node(
                        id,
                        "Test",
                        gender,
                        LifeStatus.UNKNOWN,
                        null,
                        null,
                        null,
                        null,
                        null,
                        false,
                        null));
    }
}
