package com.company.project.module.familytree.support.kinship;

import static org.assertj.core.api.Assertions.assertThat;

import com.company.project.module.familytree.dto.response.KinshipResponse.Relation;
import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.KinshipJuniorAddress;
import com.company.project.module.familytree.enums.KinshipPolicy;
import com.company.project.module.familytree.enums.KinshipVocabulary;
import com.company.project.module.familytree.enums.LifeStatus;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.PartnershipState;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.model.FamilyGraphSnapshot;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

class VietnameseKinshipExtendedGenerationTest {
    private final BloodKinshipCalculator blood = new BloodKinshipCalculator();
    private final FamilyKinshipCalculator family =
            new FamilyKinshipCalculator(new RelationshipTemporalEvaluator());
    private final VietnameseKinshipResolver resolver =
            new VietnameseKinshipResolver(new KinshipOrderResolver());
    private final Map<Long, FamilyGraphSnapshot.Node> nodes = new LinkedHashMap<>();
    private final List<FamilyGraphSnapshot.Edge> edges = new ArrayList<>();
    private final List<FamilyGraphSnapshot.Order> orders = new ArrayList<>();
    private KinshipPolicy policy = KinshipPolicy.PARENT_ORDER;
    private KinshipVocabulary vocabulary = KinshipVocabulary.NORTHERN;

    @ParameterizedTest
    @CsvSource({
        "4, NORTHERN, FATHER, FATHER, kỵ ông nội, chút",
        "4, NORTHERN, MOTHER, MOTHER, kỵ bà ngoại, chút",
        "4, CENTRAL, FATHER, MOTHER, kỵ bà nội, chút",
        "4, SOUTHERN, MOTHER, FATHER, ông sơ ngoại, chút",
        "4, SOUTHERN, FATHER, MOTHER, bà sơ nội, chút",
        "4, NORTHERN, UNSPECIFIED, UNSPECIFIED, kỵ, chút",
        "4, SOUTHERN, UNSPECIFIED, UNSPECIFIED, sơ, chút",
        "5, NORTHERN, FATHER, FATHER, tổ tiên bên nội, chít",
        "5, CENTRAL, MOTHER, MOTHER, tổ tiên bên ngoại, chít",
        "5, SOUTHERN, FATHER, MOTHER, tổ tiên bên nội, chít",
        "5, SOUTHERN, UNSPECIFIED, UNSPECIFIED, tổ tiên, chít"
    })
    void directAncestorsFourAndFiveGenerationsHaveReciprocalAddresses(
            int depth, KinshipVocabulary selected, ParentRole side, ParentRole ancestorRole,
            String elder, String junior) {
        vocabulary = selected;
        policy = KinshipPolicy.DESCRIPTIVE;
        long child = branch(1, depth, 10, side, ancestorRole, ParentageKind.BIOLOGICAL);
        Relation raw = raw(child, 1);
        Relation result = resolve(child, 1);
        assertThat(result.fromCallsTo()).isEqualTo(elder);
        assertThat(result.toCallsFrom()).isEqualTo(junior);
        assertThat(result.fromToDescription()).isEqualTo("tổ tiên cách " + depth + " thế hệ");
        assertThat(result.toFromDescription()).isEqualTo("hậu duệ cách " + depth + " thế hệ");
        assertThat(result.paths()).isEqualTo(raw.paths());
        assertReciprocal(result, resolve(1, child));
    }

    @ParameterizedTest
    @CsvSource({
        "1, 3, MALE, FATHER, NORTHERN, ông bác (anh của ông nội), cháu",
        "1, 3, FEMALE, FATHER, SOUTHERN, bà cô (chị của ông nội), cháu",
        "1, 3, MALE, MOTHER, SOUTHERN, ông cậu (anh của bà nội), cháu",
        "1, 4, MALE, FATHER, NORTHERN, cụ ông họ (anh của cụ ông nội), chắt",
        "1, 5, FEMALE, FATHER, SOUTHERN, bà sơ họ (chị của kỵ ông nội), chút",
        "2, 3, MALE, FATHER, NORTHERN, bác họ (anh họ của cha), cháu họ",
        "3, 4, FEMALE, MOTHER, SOUTHERN, dì họ (chị họ của mẹ), cháu họ",
        "4, 5, MALE, MOTHER, SOUTHERN, cậu họ (anh họ của mẹ), cháu họ",
        "2, 4, FEMALE, FATHER, NORTHERN, bà bác họ (chị họ của ông nội), cháu họ",
        "2, 5, MALE, FATHER, SOUTHERN, ông cố họ (anh họ của cụ ông nội), chắt họ"
    })
    void distantCollateralKeepsGenerationAndBranchMeaning(
            int elderUp, int juniorUp, Gender elderGender, ParentRole referenceRole,
            KinshipVocabulary selected, String elder, String junior) {
        vocabulary = selected;
        long relative = branch(1, elderUp, 10, ParentRole.FATHER,
                ParentRole.FATHER, ParentageKind.BIOLOGICAL);
        long descendant = branch(1, juniorUp, 30, ParentRole.FATHER,
                ParentRole.FATHER, ParentageKind.BIOLOGICAL);
        gender(relative, elderGender);
        int gap = juniorUp - elderUp;
        long referenceAncestor = 30 + elderUp - 1;
        setRole(referenceAncestor, referenceAncestor + 1, referenceRole);
        orders.add(new FamilyGraphSnapshot.Order(1L, 10L, 30L));

        Relation result = resolve(descendant, relative);

        assertThat(result.fromCallsTo()).isEqualTo(elder);
        assertThat(result.toCallsFrom()).isEqualTo(junior);
        assertThat(result.fromUp()).isEqualTo(juniorUp);
        assertThat(result.toUp()).isEqualTo(elderUp);
        assertThat(result.removed()).isEqualTo(gap);
        assertThat(result.type()).isEqualTo(elderUp == 1 ? "NEPHEW_NIECE" : "COUSINS");
        assertThat(result.fromCallsTo()).doesNotContain("ruột");
        assertThat(result.missingFacts()).doesNotContain(
                "PARENT_SIBLING_ORDER_UNAVAILABLE", "COUSIN_ORDER_POLICY_REQUIRED");
        assertReciprocal(result, resolve(relative, descendant));
    }

    @ParameterizedTest
    @CsvSource({
        "1, 3, ông bác hoặc ông chú (người nam cùng thế hệ (chưa rõ thứ bậc) của ông nội)",
        "2, 3, bác họ hoặc chú họ (người nam cùng thế hệ (chưa rõ thứ bậc) họ của cha)",
        "2, 4, ông bác họ hoặc ông chú họ (người nam cùng thế hệ (chưa rõ thứ bậc) họ của ông nội)"
    })
    void uncertainTitlesKeepGenerationAndCollateralQualifierForEachAlternative(
            int elderUp, int juniorUp, String title) {
        long relative = branch(1, elderUp, 10, ParentRole.FATHER,
                ParentRole.FATHER, ParentageKind.BIOLOGICAL);
        long descendant = branch(1, juniorUp, 30, ParentRole.FATHER,
                ParentRole.FATHER, ParentageKind.BIOLOGICAL);
        Relation result = resolve(descendant, relative);
        assertThat(result.fromCallsTo()).isEqualTo(title);
        assertReciprocal(result, resolve(relative, descendant));
    }

    @Test
    void removedCousinAgePolicyComparesSameGenerationAncestorNotYoungSubject() {
        policy = KinshipPolicy.AGE_ORDER;
        long relative = branch(1, 2, 10, ParentRole.FATHER,
                ParentRole.FATHER, ParentageKind.BIOLOGICAL);
        long descendant = branch(1, 3, 30, ParentRole.FATHER,
                ParentRole.FATHER, ParentageKind.BIOLOGICAL);
        birth(relative, 2000);
        birth(31, 1970);
        birth(descendant, 1990);
        // Branch order would say bác; AGE_ORDER compares the relative with the subject's father.
        orders.add(new FamilyGraphSnapshot.Order(1L, 10L, 30L));
        Relation result = resolve(descendant, relative);
        assertThat(result.fromCallsTo()).isEqualTo("chú họ (em họ của cha)");
        assertThat(result.toCallsFrom()).isEqualTo("cháu họ");
        assertReciprocal(result, resolve(relative, descendant));
    }

    @Test
    void missingOrderKeepsGenerationButConflictingOrderCannotChooseTitle() {
        long elder = branch(1, 1, 10, ParentRole.FATHER,
                ParentRole.FATHER, ParentageKind.BIOLOGICAL);
        long child = branch(1, 4, 30, ParentRole.FATHER,
                ParentRole.FATHER, ParentageKind.BIOLOGICAL);
        assertThat(resolve(child, elder).fromCallsTo())
                .isEqualTo("cụ ông họ (người nam cùng thế hệ (chưa rõ thứ bậc) của cụ ông nội)");
        orders.add(new FamilyGraphSnapshot.Order(1L, 10L, 30L));
        orders.add(new FamilyGraphSnapshot.Order(1L, 30L, 10L));
        Relation conflict = resolve(child, elder);
        assertThat(conflict.missingFacts()).contains("ORDER_CONFLICT");
        assertThat(conflict.fromCallsTo()).isEqualTo(raw(child, elder).fromCallsTo());
    }

    @ParameterizedTest
    @ValueSource(ints = {4, 5})
    void familyLineAndTruncatedProofPreserveBasisAndUncertainty(int depth) {
        long child = branch(1, depth, 10, ParentRole.FATHER,
                ParentRole.FATHER, ParentageKind.ADOPTIVE);
        FamilyGraphSnapshot graph = graph();
        Relation raw = family.calculate(graph, child, 1L, null, 20, 20).relations().get(0);
        Relation result = resolver.resolve(graph, child, 1L, raw);
        assertThat(result.toCallsFrom()).startsWith(depth == 4 ? "chút" : "chít");
        assertThat(result.fromCallsTo()).contains("tuyến gia đình được ghi nhận: nuôi");
        assertThat(result.basis()).isEqualTo("ADOPTIVE");
        assertThat(result.paths()).isEqualTo(raw.paths());
        assertThat(resolver.resolve(graph, child, 1L,
                raw.toBuilder().explanationsTruncated(true).build()).fromCallsTo())
                .isEqualTo(raw.fromCallsTo());
        edges.remove(1);
        assertThat(resolver.resolve(graph(), child, 1L, raw).fromCallsTo())
                .isEqualTo(raw.fromCallsTo());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void collateralNeedsCompleteProofInBothDirections(boolean reverse) {
        long relative = branch(1, 2, 10, ParentRole.FATHER,
                ParentRole.FATHER, ParentageKind.BIOLOGICAL);
        long child = branch(1, 5, 30, ParentRole.FATHER,
                ParentRole.FATHER, ParentageKind.BIOLOGICAL);
        orders.add(new FamilyGraphSnapshot.Order(1L, 10L, 30L));
        long from = reverse ? relative : child;
        long to = reverse ? child : relative;
        Relation raw = raw(from, to);
        Relation truncated = resolver.resolve(graph(), from, to,
                raw.toBuilder().explanationsTruncated(true).build());
        assertThat(truncated.fromCallsTo()).isEqualTo(raw.fromCallsTo());
        assertThat(truncated.missingFacts()).contains("ORDER_PROOFS_TRUNCATED");
        edges.remove(3);
        Relation incomplete = resolver.resolve(graph(), from, to, raw);
        assertThat(incomplete.fromCallsTo()).isEqualTo(raw.fromCallsTo());
        assertThat(incomplete.toCallsFrom()).isEqualTo(raw.toCallsFrom());
    }

    @ParameterizedTest
    @ValueSource(ints = {3, 4})
    void longAffinalPathIsNotRelabeledAsBloodAncestor(int parentSteps) {
        long child = branch(1, parentSteps, 10, ParentRole.FATHER,
                ParentRole.FATHER, ParentageKind.BIOLOGICAL);
        node(90);
        edges.add(new FamilyGraphSnapshot.Edge(90L, 0, 1L, 90L, RelationshipType.SPOUSE,
                null, null, PartnershipState.ACTIVE, "fixture", null, null, null));
        FamilyGraphSnapshot graph = graph();
        Relation raw = family.calculate(graph, child, 90L, null, 20, 20).relations().get(0);
        Relation result = resolver.resolve(graph, child, 90L, raw);
        assertThat(result.type()).isEqualTo("AFFINITY");
        assertThat(result.basis()).isEqualTo("FAMILY_PATH");
        assertThat(result.paths().get(0).edgeIds()).hasSize(parentSteps + 1);
        assertThat(result.fromCallsTo()).isEqualTo(raw.fromCallsTo()).startsWith("chồng của ");
        assertThat(blood.calculate(graph, child, 90L, 20, 20).relations()).isEmpty();
    }

    @Test
    void fiveGenerationCollateralUsesExactDescriptionInsteadOfInventedTitle() {
        long relative = branch(1, 1, 10, ParentRole.FATHER,
                ParentRole.FATHER, ParentageKind.BIOLOGICAL);
        long child = branch(1, 6, 30, ParentRole.FATHER,
                ParentRole.FATHER, ParentageKind.BIOLOGICAL);
        orders.add(new FamilyGraphSnapshot.Order(1L, 10L, 30L));
        Relation result = resolve(child, relative);
        assertThat(result.fromCallsTo()).isEqualTo("anh của tổ tiên bên nội");
        assertThat(result.toCallsFrom()).isEqualTo("chít");
        assertReciprocal(result, resolve(relative, child));
    }

    @ParameterizedTest
    @MethodSource("distances")
    void allParentPathShapesThroughFiveGenerationsKeepReciprocalLabelsAndDistances(
            int fromUp, int toUp, KinshipPolicy selectedPolicy, KinshipVocabulary selectedVocabulary) {
        policy = selectedPolicy;
        vocabulary = selectedVocabulary;
        long from = branch(1, fromUp, 10, ParentRole.FATHER,
                ParentRole.FATHER, ParentageKind.BIOLOGICAL);
        long to = branch(1, toUp, 30, ParentRole.FATHER,
                ParentRole.FATHER, ParentageKind.BIOLOGICAL);
        if (fromUp > 0 && toUp > 0) {
            orders.add(new FamilyGraphSnapshot.Order(1L, 10L, 30L));
        }
        Relation result = resolve(from, to);
        assertThat(result.fromUp()).isEqualTo(fromUp);
        assertThat(result.toUp()).isEqualTo(toUp);
        assertThat(result.paths().get(0).edgeIds()).hasSize(fromUp + toUp);
        assertThat(result.basis()).isEqualTo("BIOLOGICAL");
        assertThat(result.paths()).isEqualTo(raw(from, to).paths());
        if (fromUp >= 2) {
            assertThat(result.type()).isEqualTo("COUSINS");
            assertThat(result.cousinDegree()).isEqualTo(fromUp - 1);
            if (fromUp == toUp && policy == KinshipPolicy.PARENT_ORDER) {
                assertThat(result.fromCallsTo()).isEqualTo("em họ");
                assertThat(result.toCallsFrom()).isEqualTo("anh họ");
            }
        }
        assertReciprocal(result, resolve(to, from));
    }

    static Stream<Arguments> distances() {
        List<Arguments> cases = new ArrayList<>();
        for (int a = 0; a <= 5; a++) {
            for (int b = Math.max(1, a); b <= 5; b++) {
                for (KinshipPolicy selectedPolicy : KinshipPolicy.values()) {
                    for (KinshipVocabulary selectedVocabulary : KinshipVocabulary.values()) {
                        cases.add(Arguments.of(a, b, selectedPolicy, selectedVocabulary));
                    }
                }
            }
        }
        return cases.stream();
    }

    private void assertReciprocal(Relation forward, Relation reverse) {
        assertThat(reverse.fromCallsTo()).isEqualTo(forward.toCallsFrom());
        assertThat(reverse.toCallsFrom()).isEqualTo(forward.fromCallsTo());
        assertThat(reverse.fromToDescription()).isEqualTo(forward.toFromDescription());
        assertThat(reverse.toFromDescription()).isEqualTo(forward.fromToDescription());
        assertThat(reverse.fromUp()).isEqualTo(forward.toUp());
        assertThat(reverse.toUp()).isEqualTo(forward.fromUp());
    }

    private Relation raw(long from, long to) {
        return blood.calculate(graph(), from, to, 20, 20).relations().get(0);
    }

    private Relation resolve(long from, long to) {
        return resolver.resolve(graph(), from, to, raw(from, to));
    }

    private FamilyGraphSnapshot graph() {
        return new FamilyGraphSnapshot(1L, 0, policy, vocabulary, KinshipJuniorAddress.CON,
                Map.of(), nodes, edges, orders, false);
    }

    private long branch(long root, int depth, long start, ParentRole firstRole,
            ParentRole ancestorRole, ParentageKind kind) {
        node(root);
        long parent = root;
        for (int i = 0; i < depth; i++) {
            long child = start + i;
            node(child);
            ParentRole role = i == 0 ? ancestorRole : i == depth - 1 ? firstRole : ParentRole.FATHER;
            edges.add(new FamilyGraphSnapshot.Edge((long) edges.size() + 1, 0, parent, child,
                    RelationshipType.PARENT_CHILD, kind, role, null, null, null, null, null));
            parent = child;
        }
        return parent;
    }

    private void setRole(long parent, long child, ParentRole role) {
        for (int i = 0; i < edges.size(); i++) {
            var edge = edges.get(i);
            if (edge.fromMemberId() == parent && edge.toMemberId() == child) {
                edges.set(i, new FamilyGraphSnapshot.Edge(edge.id(), 0, parent, child,
                        edge.type(), edge.kind(), role, null, null, null, null, null));
            }
        }
    }

    private void node(long id) {
        nodes.putIfAbsent(id, new FamilyGraphSnapshot.Node(id, "Fixture", Gender.MALE,
                LifeStatus.UNKNOWN, null, null, null, null, null, false, null));
    }

    private void gender(long id, Gender gender) {
        nodes.put(id, new FamilyGraphSnapshot.Node(id, "Fixture", gender,
                LifeStatus.UNKNOWN, null, null, null, null, null, false, null));
    }

    private void birth(long id, int year) {
        var date = LocalDate.of(year, 1, 1);
        nodes.put(id, new FamilyGraphSnapshot.Node(id, "Fixture", nodes.get(id).gender(),
                LifeStatus.UNKNOWN, year, date, date, null, null, false, null));
    }
}
