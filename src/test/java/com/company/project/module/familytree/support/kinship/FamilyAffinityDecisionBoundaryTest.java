package com.company.project.module.familytree.support.kinship;

import static org.assertj.core.api.Assertions.assertThat;

import com.company.project.module.familytree.dto.response.KinshipResponse.Relation;
import com.company.project.module.familytree.enums.DatePrecision;
import com.company.project.module.familytree.enums.DateQualifier;
import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.GenealogyCalendar;
import com.company.project.module.familytree.enums.KinshipJuniorAddress;
import com.company.project.module.familytree.enums.KinshipPolicy;
import com.company.project.module.familytree.enums.KinshipTerm;
import com.company.project.module.familytree.enums.KinshipVocabulary;
import com.company.project.module.familytree.enums.LifeStatus;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.PartnershipState;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.model.FamilyGraphSnapshot;
import com.company.project.module.familytree.model.FamilyGraphSnapshot.Bounds;
import com.company.project.module.familytree.model.FamilyGraphSnapshot.Edge;
import com.company.project.module.familytree.model.FamilyGraphSnapshot.Node;
import com.company.project.module.familytree.model.FamilyGraphSnapshot.Order;
import com.company.project.module.familytree.model.KinshipAnalysis;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/** Public FAMILY calculations over immutable facts; no inferred sex, seniority or blood parentage. */
class FamilyAffinityDecisionBoundaryTest {
    private static final LocalDate AS_OF = LocalDate.of(2020, 6, 15);
    private static final Bounds PARTNERSHIP_START = exact(LocalDate.of(2000, 1, 1));
    private static final Bounds PARTNERSHIP_END = exact(LocalDate.of(2040, 12, 31));

    private final FamilyKinshipCalculator calculator =
            new FamilyKinshipCalculator(new RelationshipTemporalEvaluator());
    private final Map<Long, Node> nodes = new LinkedHashMap<>();
    private final List<Edge> edges = new ArrayList<>();
    private final List<Order> orders = new ArrayList<>();
    private Map<KinshipTerm, String> overrides = Map.of();

    @ParameterizedTest
    @ValueSource(ints = {2, 3})
    void sameTemporalEpisodesRetainEachProofUntilTheExplanationBudgetIsReached(int maxPaths) {
        person(1, Gender.UNKNOWN);
        person(2, Gender.MALE);
        person(3, Gender.FEMALE);
        parent(1, 1, 2, ParentageKind.BIOLOGICAL, ParentRole.FATHER);
        partnership(2, 2, 3, RelationshipType.SPOUSE);
        partnership(3, 2, 3, RelationshipType.SPOUSE);
        partnership(4, 2, 3, RelationshipType.SPOUSE);
        FamilyGraphSnapshot graph = graph();

        var forward = calculator.calculate(graph, 1L, 3L, AS_OF, 6, maxPaths);
        var reverse = calculator.calculate(graph, 3L, 1L, AS_OF, 6, maxPaths);

        assertThat(forward.limited()).isFalse();
        assertThat(reverse.limited()).isFalse();
        assertThat(forward.relations()).hasSize(1);
        assertThat(reverse.relations()).hasSize(1);
        var relation = forward.relations().get(0);
        var reversed = reverse.relations().get(0);
        assertLabels(relation, "con dâu", "cha của chồng", "con dâu", "cha của chồng",
                "DEFINITELY_ACTIVE");
        assertLabels(reversed, "cha của chồng", "con dâu", "cha của chồng", "con dâu",
                "DEFINITELY_ACTIVE");
        assertThat(relation.explanationsTruncated()).isEqualTo(maxPaths == 2);
        assertThat(reversed.explanationsTruncated()).isEqualTo(maxPaths == 2);
        assertThat(relation.paths()).hasSize(maxPaths);
        assertThat(reversed.paths()).hasSize(maxPaths);
        for (int index = 0; index < maxPaths; index++) {
            long sourceEpisodeId = index + 2L;
            var proof = relation.paths().get(index);
            assertThat(proof.fromMembers()).containsExactly(1L, 2L, 3L);
            assertThat(proof.toMembers()).containsExactly(3L);
            assertThat(proof.edgeIds()).containsExactly(1L, sourceEpisodeId);
            assertThat(proof.commonAncestorId()).isNull();
            assertThat(proof.temporalState()).isEqualTo("DEFINITELY_ACTIVE");
            var reverseProof = reversed.paths().get(index);
            assertThat(reverseProof.fromMembers()).containsExactly(3L, 2L, 1L);
            assertThat(reverseProof.toMembers()).containsExactly(1L);
            assertThat(reverseProof.edgeIds()).containsExactly(sourceEpisodeId, 1L);
            assertThat(reverseProof.commonAncestorId()).isNull();
            assertThat(reverseProof.temporalState()).isEqualTo("DEFINITELY_ACTIVE");
        }
    }

    @ParameterizedTest
    @CsvSource({
            "FEMALE, MALE, MALE, true, OLDER_SISTER_HUSBAND, WIFE_YOUNGER_BROTHER, anh rể Hai, cậu Út, chồng của chị, em của vợ",
            "FEMALE, MALE, MALE, false, YOUNGER_SISTER_HUSBAND, WIFE_OLDER_BROTHER, em rể Út, anh vợ Hai, chồng của em, anh của vợ",
            "MALE, FEMALE, FEMALE, false, YOUNGER_BROTHER_WIFE, HUSBAND_OLDER_SISTER, em dâu Út, chị chồng Hai, vợ của em, chị của chồng"
    })
    void siblingInLawOverridesApplyOnlyToTheProvenGenderAndOrder(
            Gender siblingGender, Gender partnerGender, Gender selfGender, boolean siblingOlder,
            KinshipTerm forwardTerm, KinshipTerm reverseTerm, String forwardCall, String reverseCall,
            String forwardDescription, String reverseDescription) {
        siblingFamily(selfGender, siblingGender, partnerGender, RelationshipType.SPOUSE);
        orders.add(new Order(1L, siblingOlder ? 3L : 2L, siblingOlder ? 2L : 3L));
        overrides = Map.of(forwardTerm, forwardCall, reverseTerm, reverseCall);

        assertBothDirections(List.of(2L, 1L, 3L, 4L), List.of(1L, 2L, 3L),
                forwardCall, reverseCall, forwardDescription, reverseDescription, "DEFINITELY_ACTIVE");
    }

    @ParameterizedTest
    @CsvSource({
            "MALE, MALE, chồng của anh, em của chồng",
            "FEMALE, FEMALE, vợ của chị, em của vợ",
            "UNKNOWN, FEMALE, vợ của người lớn hơn (chưa rõ giới tính), em của phối ngẫu (chưa rõ giới tính)",
            "OTHER, MALE, chồng của người lớn hơn (chưa rõ giới tính), em của phối ngẫu (chưa rõ giới tính)"
    })
    void sameGenderOrUnknownSiblingGenderKeepsTheRecordedFamilyDescription(
            Gender siblingGender, Gender partnerGender, String forward, String reverse) {
        siblingFamily(Gender.FEMALE, siblingGender, partnerGender, RelationshipType.SPOUSE);
        orders.add(new Order(1L, 3L, 2L));
        marriageOnlySiblingOverrides();

        assertBothDirections(List.of(2L, 1L, 3L, 4L), List.of(1L, 2L, 3L),
                forward, reverse, forward, reverse, "DEFINITELY_ACTIVE");
    }

    @ParameterizedTest
    @CsvSource({
            "MALE, UNKNOWN, phối ngẫu (chưa rõ giới tính) của anh, em của chồng",
            "FEMALE, OTHER, phối ngẫu (chưa rõ giới tính) của chị, em của vợ"
    })
    void unknownPartnerGenderDoesNotTurnSiblingIntoWifeOrHusband(
            Gender siblingGender, Gender partnerGender, String forward, String reverse) {
        siblingFamily(Gender.FEMALE, siblingGender, partnerGender, RelationshipType.SPOUSE);
        orders.add(new Order(1L, 3L, 2L));
        marriageOnlySiblingOverrides();

        assertBothDirections(List.of(2L, 1L, 3L, 4L), List.of(1L, 2L, 3L),
                forward, reverse, forward, reverse, "DEFINITELY_ACTIVE");
    }

    @Test
    void anUnmarriedPartnershipDoesNotUseMarriageOnlySiblingOverrides() {
        siblingFamily(Gender.FEMALE, Gender.MALE, Gender.FEMALE, RelationshipType.PARTNER);
        orders.add(new Order(1L, 3L, 2L));
        overrides = Map.of(KinshipTerm.OLDER_BROTHER_WIFE, "chị dâu Hai",
                KinshipTerm.HUSBAND_YOUNGER_SISTER, "em chồng Út");

        assertBothDirections(List.of(2L, 1L, 3L, 4L), List.of(1L, 2L, 3L),
                "bạn đời của anh", "em của bạn đời", "bạn đời của anh", "em của bạn đời",
                "DEFINITELY_ACTIVE");
    }

    @ParameterizedTest
    @CsvSource({"UNKNOWN, chưa rõ thứ bậc", "CONFLICT, thứ bậc mâu thuẫn"})
    void unprovenOrConflictingSeniorityRetainsItsReasonAndDoesNotUseCustomTerms(
            String evidence, String reason) {
        siblingFamily(Gender.MALE, Gender.MALE, Gender.FEMALE, RelationshipType.SPOUSE);
        if (evidence.equals("CONFLICT")) {
            born(2, Gender.MALE, LocalDate.of(1980, 1, 1));
            born(3, Gender.MALE, LocalDate.of(1990, 1, 1));
            orders.add(new Order(1L, 3L, 2L));
        }
        overrides = Map.of(KinshipTerm.OLDER_BROTHER_WIFE, "chị dâu Hai",
                KinshipTerm.YOUNGER_BROTHER_WIFE, "em dâu Út",
                KinshipTerm.HUSBAND_OLDER_BROTHER, "anh chồng Hai",
                KinshipTerm.HUSBAND_YOUNGER_BROTHER, "em chồng Út");
        String forward = "vợ của người cùng cha (" + reason + ")";
        String reverse = "người cùng cha (" + reason + ") của chồng";

        assertBothDirections(List.of(2L, 1L, 3L, 4L), List.of(1L, 2L, 3L),
                forward, reverse, forward, reverse, "DEFINITELY_ACTIVE");
    }

    @ParameterizedTest
    @MethodSource("missingGrandparentRoles")
    void aGrandparentRoleIsNotInventedForLegacyMissingParentRoles(
            ParentRole elderRole, ParentRole youngerRole, String reverse) {
        grandchildFamily(ParentageKind.BIOLOGICAL, ParentageKind.BIOLOGICAL,
                elderRole, youngerRole, Gender.MALE, Gender.FEMALE, RelationshipType.SPOUSE);

        assertBothDirections(List.of(1L, 2L, 3L, 4L), List.of(1L, 2L, 3L),
                "cháu dâu", reverse, "cháu dâu", reverse, "DEFINITELY_ACTIVE");
    }

    static Stream<Arguments> missingGrandparentRoles() {
        return Stream.of(
                Arguments.of(ParentRole.UNSPECIFIED, ParentRole.FATHER, "cha/mẹ của cha của chồng"),
                Arguments.of(ParentRole.FATHER, ParentRole.UNSPECIFIED, "cha của cha/mẹ của chồng"),
                Arguments.of(null, ParentRole.FATHER, "cha/mẹ của cha của chồng"),
                Arguments.of(ParentRole.FATHER, null, "cha của cha/mẹ của chồng"));
    }

    @ParameterizedTest
    @CsvSource({"MOTHER, FATHER, bà nội của chồng", "MOTHER, MOTHER, bà ngoại của chồng"})
    void knownMaternalGrandparentRolesUseTheCorrectSideWithoutChangingProof(
            ParentRole elderRole, ParentRole youngerRole, String reverse) {
        grandchildFamily(ParentageKind.BIOLOGICAL, ParentageKind.BIOLOGICAL,
                elderRole, youngerRole, Gender.MALE, Gender.FEMALE, RelationshipType.SPOUSE);

        assertBothDirections(List.of(1L, 2L, 3L, 4L), List.of(1L, 2L, 3L),
                "cháu dâu", reverse, "cháu dâu", reverse, "DEFINITELY_ACTIVE");
    }

    @ParameterizedTest
    @MethodSource("qualifiedGrandchildPaths")
    void adoptiveOrLegalStepsRemainExplicitInsteadOfBecomingABiologicalGrandchild(
            ParentageKind elderKind, ParentageKind youngerKind, String forward, String reverse) {
        grandchildFamily(elderKind, youngerKind, ParentRole.FATHER, ParentRole.MOTHER,
                Gender.MALE, Gender.FEMALE, RelationshipType.SPOUSE);
        overrides = Map.of(KinshipTerm.GRANDDAUGHTER_IN_LAW, "cháu dâu nhà gọi");

        assertBothDirections(List.of(1L, 2L, 3L, 4L), List.of(1L, 2L, 3L),
                forward, reverse, forward, reverse, "POSSIBLY_ACTIVE");
    }

    static Stream<Arguments> qualifiedGrandchildPaths() {
        return Stream.of(
                Arguments.of(ParentageKind.ADOPTIVE, ParentageKind.BIOLOGICAL,
                        "vợ của con của con nuôi", "cha nuôi của mẹ của chồng"),
                Arguments.of(ParentageKind.LEGAL, ParentageKind.BIOLOGICAL,
                        "vợ của con của con theo quan hệ pháp lý được ghi nhận",
                        "cha pháp lý (được ghi nhận) của mẹ của chồng"),
                Arguments.of(ParentageKind.BIOLOGICAL, ParentageKind.ADOPTIVE,
                        "vợ của con nuôi của con", "cha của mẹ nuôi của chồng"),
                Arguments.of(ParentageKind.BIOLOGICAL, ParentageKind.LEGAL,
                        "vợ của con theo quan hệ pháp lý được ghi nhận của con",
                        "cha của mẹ pháp lý (được ghi nhận) của chồng"),
                Arguments.of(ParentageKind.ADOPTIVE, ParentageKind.LEGAL,
                        "vợ của con theo quan hệ pháp lý được ghi nhận của con nuôi",
                        "cha nuôi của mẹ pháp lý (được ghi nhận) của chồng"),
                Arguments.of(ParentageKind.LEGAL, ParentageKind.ADOPTIVE,
                        "vợ của con nuôi của con theo quan hệ pháp lý được ghi nhận",
                        "cha pháp lý (được ghi nhận) của mẹ nuôi của chồng"));
    }

    @Test
    void anUnmarriedGrandchildPathIgnoresMarriageSpecificGrandchildOverrides() {
        grandchildFamily(ParentageKind.BIOLOGICAL, ParentageKind.BIOLOGICAL,
                ParentRole.FATHER, ParentRole.MOTHER, Gender.MALE, Gender.FEMALE, RelationshipType.PARTNER);
        overrides = Map.of(KinshipTerm.GRANDDAUGHTER_IN_LAW, "cháu dâu nhà gọi",
                KinshipTerm.GRANDSON_IN_LAW, "cháu rể nhà gọi");

        assertBothDirections(List.of(1L, 2L, 3L, 4L), List.of(1L, 2L, 3L),
                "bạn đời của cháu", "ông ngoại của bạn đời", "bạn đời của cháu", "ông ngoại của bạn đời",
                "DEFINITELY_ACTIVE");
    }

    @ParameterizedTest
    @CsvSource({
            "MALE, FEMALE, GRANDDAUGHTER_IN_LAW, cháu dâu nhà gọi, cháu dâu, ông ngoại của chồng",
            "FEMALE, MALE, GRANDSON_IN_LAW, cháu rể nhà gọi, cháu rể, ông ngoại của vợ"
    })
    void aProvenGrandchildSpouseUsesOnlyTheAppropriateCustomTerm(
            Gender grandchildGender, Gender partnerGender, KinshipTerm term,
            String customCall, String forwardDescription, String reverse) {
        grandchildFamily(ParentageKind.BIOLOGICAL, ParentageKind.BIOLOGICAL,
                ParentRole.FATHER, ParentRole.MOTHER, grandchildGender, partnerGender, RelationshipType.SPOUSE);
        overrides = Map.of(term, customCall);

        assertBothDirections(List.of(1L, 2L, 3L, 4L), List.of(1L, 2L, 3L),
                customCall, reverse, forwardDescription, reverse, "DEFINITELY_ACTIVE");
    }

    @ParameterizedTest
    @CsvSource({"4997, false, 1", "4998, true, 0"})
    void exactTraversalBudgetSeparatesFoundAffinityFromIncompleteSearch(
            int unrelatedChildren, boolean limited, int expectedRelations) {
        person(1, Gender.UNKNOWN);
        person(2, Gender.MALE);
        person(3, Gender.FEMALE);
        parent(1, 1, 2, ParentageKind.BIOLOGICAL, ParentRole.FATHER);
        partnership(2, 2, 3, RelationshipType.SPOUSE);
        for (int i = 0; i < unrelatedChildren; i++) {
            long child = 1000L + i;
            person(child, Gender.UNKNOWN);
            parent(3L + i, 1, child, ParentageKind.BIOLOGICAL, ParentRole.FATHER);
        }

        KinshipAnalysis result = calculator.calculate(graph(), 1L, 3L, AS_OF, 6, 5);

        assertThat(result.limited()).isEqualTo(limited);
        assertThat(result.relations()).hasSize(expectedRelations);
        if (expectedRelations == 1) {
            var relation = result.relations().get(0);
            assertLabels(relation, "con dâu", "cha của chồng", "con dâu", "cha của chồng",
                    "DEFINITELY_ACTIVE");
            assertSingleProof(relation, List.of(1L, 2L, 3L), List.of(1L, 2L), "DEFINITELY_ACTIVE");
        }
    }

    private void assertBothDirections(List<Long> memberPath, List<Long> edgePath,
            String forwardCall, String reverseCall, String forwardDescription, String reverseDescription,
            String temporalState) {
        FamilyGraphSnapshot snapshot = graph();
        Long from = memberPath.get(0);
        Long to = memberPath.get(memberPath.size() - 1);
        var forward = calculator.calculate(snapshot, from, to, AS_OF, 6, 5);
        var reverse = calculator.calculate(snapshot, to, from, AS_OF, 6, 5);
        assertThat(forward.limited()).isFalse();
        assertThat(reverse.limited()).isFalse();
        assertThat(forward.relations()).hasSize(1);
        assertThat(reverse.relations()).hasSize(1);
        var relation = forward.relations().get(0);
        var reversed = reverse.relations().get(0);
        assertLabels(relation, forwardCall, reverseCall, forwardDescription, reverseDescription, temporalState);
        assertLabels(reversed, reverseCall, forwardCall, reverseDescription, forwardDescription, temporalState);
        assertSingleProof(relation, memberPath, edgePath, temporalState);
        assertSingleProof(reversed, reversed(memberPath), reversed(edgePath), temporalState);
    }

    private void assertLabels(Relation relation, String forwardCall, String reverseCall,
            String forwardDescription, String reverseDescription, String temporalState) {
        assertThat(relation.type()).isEqualTo("AFFINITY");
        assertThat(relation.basis()).isEqualTo("FAMILY_PATH");
        assertThat(relation.fromCallsTo()).isEqualTo(forwardCall);
        assertThat(relation.toCallsFrom()).isEqualTo(reverseCall);
        assertThat(relation.fromToDescription()).isEqualTo(forwardDescription);
        assertThat(relation.toFromDescription()).isEqualTo(reverseDescription);
        assertThat(relation.temporalState()).isEqualTo(temporalState);
        assertThat(relation.commonAncestorIds()).isEmpty();
    }

    private void assertSingleProof(Relation relation, List<Long> memberPath, List<Long> edgePath,
            String temporalState) {
        assertThat(relation.explanationsTruncated()).isFalse();
        assertThat(relation.paths()).singleElement().satisfies(proof -> {
            assertThat(proof.fromMembers()).containsExactlyElementsOf(memberPath);
            assertThat(proof.toMembers()).containsExactly(memberPath.get(memberPath.size() - 1));
            assertThat(proof.edgeIds()).containsExactlyElementsOf(edgePath);
            assertThat(proof.commonAncestorId()).isNull();
            assertThat(proof.temporalState()).isEqualTo(temporalState);
        });
    }

    private List<Long> reversed(List<Long> values) {
        var result = new ArrayList<>(values);
        Collections.reverse(result);
        return result;
    }

    private void siblingFamily(Gender self, Gender sibling, Gender spouse, RelationshipType type) {
        person(1, Gender.UNKNOWN);
        person(2, self);
        person(3, sibling);
        person(4, spouse);
        parent(1, 1, 2, ParentageKind.BIOLOGICAL, ParentRole.FATHER);
        parent(2, 1, 3, ParentageKind.BIOLOGICAL, ParentRole.FATHER);
        partnership(3, 3, 4, type);
    }

    private void marriageOnlySiblingOverrides() {
        overrides = Map.of(KinshipTerm.OLDER_BROTHER_WIFE, "chị dâu Hai",
                KinshipTerm.OLDER_SISTER_HUSBAND, "anh rể Hai");
    }

    private void grandchildFamily(ParentageKind elderKind, ParentageKind youngerKind,
            ParentRole elderRole, ParentRole youngerRole, Gender grandchild, Gender spouse,
            RelationshipType partnership) {
        person(1, Gender.UNKNOWN);
        person(2, Gender.UNKNOWN);
        person(3, grandchild);
        person(4, spouse);
        parent(1, 1, 2, elderKind, elderRole);
        parent(2, 2, 3, youngerKind, youngerRole);
        partnership(3, 3, 4, partnership);
    }

    private void person(long id, Gender gender) {
        nodes.put(id, new Node(id, "Recorded person " + id, gender, LifeStatus.ALIVE,
                null, null, null, null, null, false, null));
    }

    private void born(long id, Gender gender, LocalDate date) {
        nodes.put(id, new Node(id, "Recorded person " + id, gender, LifeStatus.ALIVE,
                date.getYear(), date, date, null, null, false, null));
    }

    private void parent(long id, long from, long to, ParentageKind kind, ParentRole role) {
        edges.add(new Edge(id, 0, from, to, RelationshipType.PARENT_CHILD, kind, role,
                null, kind == ParentageKind.BIOLOGICAL ? null : "parent-episode-" + id,
                null, null, null));
    }

    private void partnership(long id, long from, long to, RelationshipType type) {
        edges.add(new Edge(id, 0, from, to, type, null, null, PartnershipState.ACTIVE,
                "partnership-episode-" + id, null, PARTNERSHIP_START, PARTNERSHIP_END));
    }

    private FamilyGraphSnapshot graph() {
        return new FamilyGraphSnapshot(91L, 17, KinshipPolicy.PARENT_ORDER, KinshipVocabulary.NORTHERN,
                KinshipJuniorAddress.CHAU, overrides, nodes, edges, orders, false);
    }

    private static Bounds exact(LocalDate date) {
        return new Bounds(GenealogyCalendar.SOLAR, DatePrecision.DAY, DateQualifier.EXACT, date, date);
    }
}
