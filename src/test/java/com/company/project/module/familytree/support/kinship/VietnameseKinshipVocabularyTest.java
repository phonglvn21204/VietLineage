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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

class VietnameseKinshipVocabularyTest {
    private final VietnameseKinshipResolver resolver =
            new VietnameseKinshipResolver(new KinshipOrderResolver());
    private final BloodKinshipCalculator blood = new BloodKinshipCalculator();
    private final FamilyKinshipCalculator family =
            new FamilyKinshipCalculator(new RelationshipTemporalEvaluator());
    private final Map<Long, FamilyGraphSnapshot.Node> nodes = new LinkedHashMap<>();
    private final List<FamilyGraphSnapshot.Edge> edges = new ArrayList<>();
    private final List<FamilyGraphSnapshot.Order> orders = new ArrayList<>();
    private KinshipPolicy policy = KinshipPolicy.PARENT_ORDER;
    private KinshipVocabulary vocabulary = KinshipVocabulary.NORTHERN;
    private KinshipJuniorAddress juniorAddress = KinshipJuniorAddress.CHAU;
    private Map<KinshipTerm, String> overrides = Map.of();

    @ParameterizedTest
    @CsvSource({
        "NORTHERN, FATHER, FATHER, cụ ông nội",
        "NORTHERN, MOTHER, MOTHER, cụ bà ngoại",
        "CENTRAL, FATHER, MOTHER, cụ bà nội",
        "SOUTHERN, FATHER, FATHER, ông cố nội",
        "SOUTHERN, MOTHER, FATHER, ông cố ngoại",
        "SOUTHERN, FATHER, MOTHER, bà cố nội",
        "NORTHERN, UNSPECIFIED, FATHER, cụ ông",
        "NORTHERN, FATHER, UNSPECIFIED, cụ nội",
        "SOUTHERN, UNSPECIFIED, UNSPECIFIED, cố"
    })
    void greatGrandparentUsesProvenRolesInBothDirections(
            KinshipVocabulary selected, ParentRole side, ParentRole ancestorRole, String title) {
        vocabulary = selected;
        policy = KinshipPolicy.DESCRIPTIVE;
        juniorAddress = KinshipJuniorAddress.CON;
        greatGrandparentFamily(side, ancestorRole, ParentageKind.BIOLOGICAL);
        FamilyGraphSnapshot graph = snapshot();

        for (long from : List.of(1L, 4L)) {
            long to = from == 1 ? 4 : 1;
            Relation raw = blood.calculate(graph, from, to, 20, 20).relations().get(0);
            Relation result = resolver.resolve(graph, from, to, raw);

            assertThat(from == 1 ? result.fromCallsTo() : result.toCallsFrom()).isEqualTo(title);
            assertThat(from == 1 ? result.toCallsFrom() : result.fromCallsTo()).isEqualTo("chắt");
            assertThat(from == 1 ? result.fromToDescription() : result.toFromDescription())
                    .isEqualTo("tổ tiên cách 3 thế hệ");
            assertThat(from == 1 ? result.toFromDescription() : result.fromToDescription())
                    .isEqualTo("hậu duệ cách 3 thế hệ");
            assertThat(result.paths()).isEqualTo(raw.paths());
            assertThat(result.type()).isEqualTo(raw.type());
            assertThat(result.basis()).isEqualTo("BIOLOGICAL");
        }
    }

    @ParameterizedTest
    @EnumSource(value = ParentageKind.class, names = {"ADOPTIVE", "LEGAL"})
    void greatGrandparentRetainsRecordedFamilyBasis(ParentageKind kind) {
        greatGrandparentFamily(ParentRole.FATHER, ParentRole.FATHER, kind);
        FamilyGraphSnapshot graph = snapshot();
        Relation raw = family.calculate(graph, 1L, 4L, null, 20, 20).relations().get(0);

        Relation result = resolver.resolve(graph, 1L, 4L, raw);

        assertThat(result.fromCallsTo()).startsWith("cụ ông nội (tuyến gia đình được ghi nhận:");
        assertThat(result.toCallsFrom()).startsWith("chắt (tuyến gia đình được ghi nhận:");
        assertThat(result.fromToDescription()).isEqualTo(raw.fromCallsTo());
        assertThat(result.toFromDescription()).isEqualTo(raw.toCallsFrom());
        assertThat(result.basis()).isEqualTo(kind.name());
        assertThat(result.paths()).isEqualTo(raw.paths());
    }

    @Test
    void greatGrandparentCannotUseIncompleteOrTruncatedProof() {
        greatGrandparentFamily(ParentRole.FATHER, ParentRole.FATHER, ParentageKind.BIOLOGICAL);
        FamilyGraphSnapshot graph = snapshot();
        Relation raw = blood.calculate(graph, 1L, 4L, 20, 20).relations().get(0);
        Relation truncated = resolver.resolve(graph, 1L, 4L,
                raw.toBuilder().explanationsTruncated(true).build());
        assertThat(truncated.fromCallsTo()).isEqualTo(raw.fromCallsTo());
        assertThat(truncated.missingFacts()).contains("ORDER_PROOFS_TRUNCATED");

        edges.remove(1);
        Relation incomplete = resolver.resolve(snapshot(), 1L, 4L, raw);
        assertThat(incomplete.fromCallsTo()).isEqualTo(raw.fromCallsTo());
        assertThat(incomplete.toCallsFrom()).isEqualTo(raw.toCallsFrom());
    }

    @Test
    void greatGrandparentWithBothPaternalAndMaternalPathsDoesNotChooseOneSide() {
        greatGrandparentFamily(ParentRole.FATHER, ParentRole.FATHER, ParentageKind.BIOLOGICAL);
        node(5, Gender.UNKNOWN);
        edges.add(parentEdge(4, 5, 1, ParentRole.MOTHER, ParentageKind.BIOLOGICAL));
        edges.add(parentEdge(5, 3, 5, ParentRole.MOTHER, ParentageKind.BIOLOGICAL));

        Relation result = resolveBlood(1, 4);

        assertThat(result.paths()).hasSize(2);
        assertThat(result.fromCallsTo()).isEqualTo("cụ ông");
        assertThat(result.toCallsFrom()).isEqualTo("chắt");
    }

    private void greatGrandparentFamily(
            ParentRole side, ParentRole ancestorRole, ParentageKind kind) {
        for (long id = 1; id <= 4; id++) {
            node(id, Gender.UNKNOWN);
        }
        edges.add(parentEdge(1, 2, 1, side, kind));
        edges.add(parentEdge(2, 3, 2, ParentRole.MOTHER, kind));
        edges.add(parentEdge(3, 4, 3, ancestorRole, kind));
    }

    @ParameterizedTest(name = "{0}, {1}, {2}, older={3}, reverse={4} -> {5}")
    @MethodSource("uncleMatrix")
    void presetsCoverBothSidesGendersOrdersAndDirections(
            KinshipVocabulary selected,
            ParentRole side,
            Gender gender,
            boolean older,
            boolean reverse,
            String title) {
        vocabulary = selected;
        uncleFamily(side, gender, ParentageKind.BIOLOGICAL);
        statedOrder(older);

        Relation result = resolveBlood(reverse ? 4 : 5, reverse ? 5 : 4);
        String description = description(side, gender, older);

        assertThat(reverse ? result.toCallsFrom() : result.fromCallsTo())
                .isEqualTo(title + " (" + description + ")");
        assertThat(reverse ? result.fromCallsTo() : result.toCallsFrom()).isEqualTo("cháu");
        assertThat(reverse ? result.toFromDescription() : result.fromToDescription())
                .contains(description);
        assertThat(result.type()).isEqualTo(reverse ? "UNCLE_AUNT" : "NEPHEW_NIECE");
        assertThat(result.basis()).isEqualTo("BIOLOGICAL");
        assertThat(result.commonAncestorIds()).containsExactly(1L);
        assertThat(result.paths()).hasSize(1);
    }

    static Stream<Arguments> uncleMatrix() {
        List<Arguments> cases = new ArrayList<>();
        for (KinshipVocabulary selected : KinshipVocabulary.values()) {
            for (ParentRole side : List.of(ParentRole.FATHER, ParentRole.MOTHER)) {
                for (Gender gender : List.of(Gender.MALE, Gender.FEMALE)) {
                    for (boolean older : List.of(false, true)) {
                        String title;
                        if (selected == KinshipVocabulary.NORTHERN && older
                                || side == ParentRole.FATHER && gender == Gender.MALE && older) {
                            title = "bác";
                        } else if (side == ParentRole.FATHER) {
                            title = gender == Gender.MALE ? "chú" : "cô";
                        } else {
                            title = gender == Gender.MALE ? "cậu" : "dì";
                        }
                        for (boolean reverse : List.of(false, true)) {
                            cases.add(Arguments.of(selected, side, gender, older, reverse, title));
                        }
                    }
                }
            }
        }
        return cases.stream();
    }

    @ParameterizedTest(name = "unknown order: {0}, {1}, {2}")
    @MethodSource("unknownOrderMatrix")
    void unknownOrderListsPossibleTitlesWithoutInventingSeniority(
            KinshipVocabulary selected, ParentRole side, Gender gender, String title) {
        vocabulary = selected;
        uncleFamily(side, gender, ParentageKind.BIOLOGICAL);

        Relation result = resolveBlood(5, 4);

        String description = (gender == Gender.MALE ? "người nam cùng thế hệ (chưa rõ thứ bậc) của " : "người nữ cùng thế hệ (chưa rõ thứ bậc) của ")
                + (side == ParentRole.FATHER ? "cha" : "mẹ");
        assertThat(result.fromCallsTo()).isEqualTo(title + " (" + description + ")");
        assertThat(result.fromToDescription()).isEqualTo(description);
        assertThat(result.toCallsFrom()).isEqualTo("cháu");
        assertThat(result.missingFacts()).contains("PARENT_SIBLING_ORDER_UNAVAILABLE");
        Relation reverse = resolveBlood(4, 5);
        assertThat(reverse.toCallsFrom()).isEqualTo(result.fromCallsTo());
        assertThat(reverse.fromCallsTo()).isEqualTo(result.toCallsFrom());
        assertThat(reverse.toFromDescription()).isEqualTo(result.fromToDescription());
    }

    static Stream<Arguments> unknownOrderMatrix() {
        List<Arguments> cases = new ArrayList<>();
        for (KinshipVocabulary selected : KinshipVocabulary.values()) {
            cases.add(Arguments.of(selected, ParentRole.FATHER, Gender.MALE, "bác hoặc chú"));
            boolean northern = selected == KinshipVocabulary.NORTHERN;
            cases.add(
                    Arguments.of(
                            selected, ParentRole.FATHER, Gender.FEMALE, northern ? "bác hoặc cô" : "cô"));
            cases.add(
                    Arguments.of(
                            selected, ParentRole.MOTHER, Gender.MALE, northern ? "bác hoặc cậu" : "cậu"));
            cases.add(
                    Arguments.of(
                            selected, ParentRole.MOTHER, Gender.FEMALE, northern ? "bác hoặc dì" : "dì"));
        }
        return cases.stream();
    }

    @ParameterizedTest
    @EnumSource(KinshipVocabulary.class)
    void descriptivePolicyNeverUsesPresetOrFamilyOverride(KinshipVocabulary selected) {
        vocabulary = selected;
        policy = KinshipPolicy.DESCRIPTIVE;
        overrides = Map.of(KinshipTerm.MATERNAL_OLDER_SISTER, "o");
        uncleFamily(ParentRole.MOTHER, Gender.FEMALE, ParentageKind.BIOLOGICAL);
        statedOrder(true);

        Relation result = resolveBlood(5, 4);

        assertThat(result.fromCallsTo()).isEqualTo("chị của mẹ");
        assertThat(result.fromToDescription()).contains("chị của mẹ");
    }

    @Test
    void explicitFamilyOverrideWinsOverSelectedPreset() {
        vocabulary = KinshipVocabulary.NORTHERN;
        overrides = Map.of(KinshipTerm.PATERNAL_OLDER_SISTER, "o");
        uncleFamily(ParentRole.FATHER, Gender.FEMALE, ParentageKind.BIOLOGICAL);
        statedOrder(true);

        Relation result = resolveBlood(5, 4);

        assertThat(result.fromCallsTo()).isEqualTo("o (chị của cha)");
        assertThat(result.fromToDescription()).contains("chị của cha");
    }

    @Test
    void identicalOlderAndYoungerOverridesAllowTitleWithoutOrder() {
        overrides =
                Map.of(
                        KinshipTerm.PATERNAL_OLDER_SISTER, "o",
                        KinshipTerm.PATERNAL_YOUNGER_SISTER, "o");
        uncleFamily(ParentRole.FATHER, Gender.FEMALE, ParentageKind.BIOLOGICAL);

        Relation result = resolveBlood(5, 4);

        assertThat(result.fromCallsTo()).startsWith("o (");
        assertThat(result.fromToDescription()).isEqualTo("người nữ cùng thế hệ (chưa rõ thứ bậc) của cha");
        assertThat(result.missingFacts()).contains("PARENT_SIBLING_ORDER_UNAVAILABLE");
    }

    @Test
    void differentOlderAndYoungerOverridesRemainExplicitAlternatives() {
        vocabulary = KinshipVocabulary.CENTRAL;
        overrides =
                Map.of(
                        KinshipTerm.PATERNAL_OLDER_SISTER, "bác gái",
                        KinshipTerm.PATERNAL_YOUNGER_SISTER, "o");
        uncleFamily(ParentRole.FATHER, Gender.FEMALE, ParentageKind.BIOLOGICAL);

        assertThat(resolveBlood(5, 4).fromCallsTo())
                .isEqualTo("bác gái hoặc o (người nữ cùng thế hệ (chưa rõ thứ bậc) của cha)");
    }

    @ParameterizedTest
    @EnumSource(KinshipVocabulary.class)
    void contradictorySourceAndDateKeepDescriptiveEvenForOrderIndependentTitles(
            KinshipVocabulary selected) {
        vocabulary = selected;
        uncleFamily(ParentRole.MOTHER, Gender.FEMALE, ParentageKind.BIOLOGICAL);
        birth(3, 1970);
        birth(4, 1980);
        statedOrder(true);

        Relation result = resolveBlood(5, 4);

        assertThat(result.fromCallsTo()).isEqualTo(neutralDescription(ParentRole.MOTHER));
        assertThat(result.missingFacts()).contains("ORDER_CONFLICT");
    }

    @Test
    void cyclicRecordedSiblingOrderDoesNotChooseFamilyOverride() {
        vocabulary = KinshipVocabulary.SOUTHERN;
        overrides =
                Map.of(
                        KinshipTerm.MATERNAL_OLDER_BROTHER, "cậu",
                        KinshipTerm.MATERNAL_YOUNGER_BROTHER, "cậu");
        uncleFamily(ParentRole.MOTHER, Gender.MALE, ParentageKind.BIOLOGICAL);
        statedOrder(true);
        statedOrder(false);

        Relation result = resolveBlood(5, 4);

        assertThat(result.fromCallsTo()).isEqualTo(neutralDescription(ParentRole.MOTHER));
        assertThat(result.missingFacts()).contains("ORDER_CONFLICT");
    }

    @ParameterizedTest
    @EnumSource(
            value = Gender.class,
            names = {"OTHER", "UNKNOWN"})
    void unknownGenderDoesNotGuessGenderedRegionalTitle(Gender gender) {
        vocabulary = KinshipVocabulary.SOUTHERN;
        uncleFamily(ParentRole.MOTHER, gender, ParentageKind.BIOLOGICAL);
        statedOrder(false);

        Relation result = resolveBlood(5, 4);

        assertThat(result.fromCallsTo()).isEqualTo("em của mẹ");
    }

    @Test
    void unknownParentRoleDoesNotGuessMaternalSide() {
        vocabulary = KinshipVocabulary.SOUTHERN;
        uncleFamily(ParentRole.UNSPECIFIED, Gender.FEMALE, ParentageKind.BIOLOGICAL);
        statedOrder(false);

        assertThat(resolveBlood(5, 4).fromCallsTo()).isEqualTo("em của cha/mẹ");
    }

    @ParameterizedTest
    @EnumSource(KinshipVocabulary.class)
    void selectedConAddressChangesSpeechWithoutChangingStructuralRelation(
            KinshipVocabulary selected) {
        vocabulary = selected;
        juniorAddress = KinshipJuniorAddress.CON;
        uncleFamily(ParentRole.MOTHER, Gender.FEMALE, ParentageKind.BIOLOGICAL);
        statedOrder(false);

        Relation younger = resolveBlood(5, 4);
        Relation elder = resolveBlood(4, 5);

        assertThat(younger.fromCallsTo()).startsWith("dì (");
        assertThat(younger.toCallsFrom()).isEqualTo("con");
        assertThat(younger.type()).isEqualTo("NEPHEW_NIECE");
        assertThat(elder.fromCallsTo()).isEqualTo("con");
        assertThat(elder.toCallsFrom()).startsWith("dì (");
        assertThat(elder.type()).isEqualTo("UNCLE_AUNT");
        assertThat(elder.fromToDescription()).contains("cháu");
    }

    @Test
    void conSettingDoesNotRelabelGrandchildAsChild() {
        juniorAddress = KinshipJuniorAddress.CON;
        uncleFamily(ParentRole.FATHER, Gender.MALE, ParentageKind.BIOLOGICAL);

        Relation result = resolveBlood(1, 5);

        assertThat(result.type()).isEqualTo("ANCESTOR");
        assertThat(result.fromCallsTo()).isEqualTo("cháu");
    }

    @ParameterizedTest
    @EnumSource(
            value = ParentageKind.class,
            names = {"ADOPTIVE", "LEGAL"})
    void recordedFamilyUncleGetsVocabularyWithoutBeingMarkedBiological(ParentageKind kind) {
        vocabulary = KinshipVocabulary.SOUTHERN;
        uncleFamily(ParentRole.MOTHER, Gender.FEMALE, kind);
        statedOrder(true);
        FamilyGraphSnapshot graph = snapshot();
        Relation raw = family.calculate(graph, 5L, 4L, null, 20, 20).relations().get(0);

        Relation result = resolver.resolve(graph, 5L, 4L, raw);

        assertThat(result.fromCallsTo()).startsWith("dì (");
        assertThat(result.fromCallsTo()).contains("tuyến gia đình được ghi nhận");
        assertThat(result.basis()).contains(kind.name()).doesNotContain("BIOLOGICAL");
        assertThat(result.type()).isEqualTo("NEPHEW_NIECE");
        assertThat(result.fromToDescription()).contains("tuyến gia đình được ghi nhận");
        assertThat(result.paths()).isEqualTo(raw.paths());
    }

    @Test
    void mixedBiologicalAndAdoptiveRoutePreservesAllBasesAndMeaning() {
        vocabulary = KinshipVocabulary.CENTRAL;
        uncleFamily(ParentRole.MOTHER, Gender.MALE, ParentageKind.BIOLOGICAL);
        edges.set(2, parentEdge(3, 3, 5, ParentRole.MOTHER, ParentageKind.ADOPTIVE));
        statedOrder(true);
        FamilyGraphSnapshot graph = snapshot();
        Relation raw = family.calculate(graph, 5L, 4L, null, 20, 20).relations().get(0);

        Relation result = resolver.resolve(graph, 5L, 4L, raw);

        assertThat(result.fromCallsTo()).startsWith("cậu (");
        assertThat(result.basis()).isEqualTo("ADOPTIVE+BIOLOGICAL");
        assertThat(result.fromToDescription()).contains("nuôi");
        assertThat(result.fromCallsTo()).contains("tuyến gia đình được ghi nhận");
    }

    @Test
    void truncatedProofCannotChoosePresetOrOverride() {
        vocabulary = KinshipVocabulary.SOUTHERN;
        overrides =
                Map.of(
                        KinshipTerm.MATERNAL_OLDER_SISTER, "dì",
                        KinshipTerm.MATERNAL_YOUNGER_SISTER, "dì");
        uncleFamily(ParentRole.MOTHER, Gender.FEMALE, ParentageKind.BIOLOGICAL);
        statedOrder(true);
        FamilyGraphSnapshot graph = snapshot();
        Relation raw = blood.calculate(graph, 5L, 4L, 20, 20).relations().get(0);
        Relation truncated = raw.toBuilder().explanationsTruncated(true).build();

        Relation result = resolver.resolve(graph, 5L, 4L, truncated);

        assertThat(result.fromCallsTo()).isEqualTo(raw.fromCallsTo());
        assertThat(result.missingFacts()).contains("ORDER_PROOFS_TRUNCATED");
        assertThat(result.explanationsTruncated()).isTrue();
    }

    @ParameterizedTest
    @MethodSource("spouseCases")
    void recordedSpouseOfParentsYoungerSiblingGetsConfiguredVocabulary(
            KinshipVocabulary selected,
            ParentRole side,
            Gender relativeGender,
            Gender spouseGender,
            boolean reverse,
            String title) {
        vocabulary = selected;
        uncleFamily(side, relativeGender, ParentageKind.BIOLOGICAL);
        statedOrder(false);
        node(6, spouseGender);
        partnership(4, 6, RelationshipType.SPOUSE);
        FamilyGraphSnapshot graph = snapshot();
        long from = reverse ? 6 : 5;
        long to = reverse ? 5 : 6;
        Relation raw = family.calculate(graph, from, to, null, 20, 20).relations().get(0);

        Relation result = resolver.resolve(graph, from, to, raw);

        assertThat(reverse ? result.toCallsFrom() : result.fromCallsTo()).startsWith(title + " (");
        assertThat(result.type()).isEqualTo("AFFINITY");
        assertThat(result.basis()).isEqualTo("FAMILY_PATH");
        assertThat(reverse ? result.toFromDescription() : result.fromToDescription())
                .contains("phối ngẫu");
        assertThat(result.paths()).isEqualTo(raw.paths());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void affinalTitleRequiresSpouseEdgeInCurrentSnapshot(boolean reverse) {
        uncleFamily(ParentRole.MOTHER, Gender.MALE, ParentageKind.BIOLOGICAL);
        statedOrder(false);
        node(6, Gender.FEMALE);
        partnership(4, 6, RelationshipType.SPOUSE);
        FamilyGraphSnapshot complete = snapshot();
        long from = reverse ? 6 : 5;
        long to = reverse ? 5 : 6;
        Relation raw = family.calculate(complete, from, to, null, 20, 20).relations().get(0);
        Relation titled = resolver.resolve(complete, from, to, raw);
        assertThat(reverse ? titled.toCallsFrom() : titled.fromCallsTo()).startsWith("mợ (");

        edges.removeIf(edge -> edge.type() == RelationshipType.SPOUSE);
        Relation result = resolver.resolve(snapshot(), from, to, raw);
        assertThat(result.fromCallsTo()).isEqualTo(raw.fromCallsTo());
        assertThat(result.toCallsFrom()).isEqualTo(raw.toCallsFrom());
        assertThat(result.paths()).isEqualTo(raw.paths());
        assertThat(result.type()).isEqualTo(raw.type());
        assertThat(result.basis()).isEqualTo(raw.basis());
    }

    static Stream<Arguments> spouseCases() {
        List<Arguments> cases = new ArrayList<>();
        for (boolean reverse : List.of(false, true)) {
            cases.add(
                    Arguments.of(
                            KinshipVocabulary.NORTHERN,
                            ParentRole.FATHER,
                            Gender.MALE,
                            Gender.FEMALE,
                            reverse,
                            "thím"));
            cases.add(
                    Arguments.of(
                            KinshipVocabulary.NORTHERN,
                            ParentRole.MOTHER,
                            Gender.MALE,
                            Gender.FEMALE,
                            reverse,
                            "mợ"));
            cases.add(
                    Arguments.of(
                            KinshipVocabulary.NORTHERN,
                            ParentRole.MOTHER,
                            Gender.FEMALE,
                            Gender.MALE,
                            reverse,
                            "chú"));
            cases.add(
                    Arguments.of(
                            KinshipVocabulary.NORTHERN,
                            ParentRole.FATHER,
                            Gender.FEMALE,
                            Gender.MALE,
                            reverse,
                            "chú"));
            cases.add(
                    Arguments.of(
                            KinshipVocabulary.SOUTHERN,
                            ParentRole.MOTHER,
                            Gender.FEMALE,
                            Gender.MALE,
                            reverse,
                            "dượng"));
            cases.add(
                    Arguments.of(
                            KinshipVocabulary.SOUTHERN,
                            ParentRole.FATHER,
                            Gender.FEMALE,
                            Gender.MALE,
                            reverse,
                            "dượng"));
        }
        return cases.stream();
    }

    @Test
    void unknownOrderSpouseListsAlternativesAndKeepsAffinity() {
        uncleFamily(ParentRole.FATHER, Gender.MALE, ParentageKind.BIOLOGICAL);
        node(6, Gender.FEMALE);
        partnership(4, 6, RelationshipType.SPOUSE);
        FamilyGraphSnapshot graph = snapshot();
        Relation raw = family.calculate(graph, 5L, 6L, null, 20, 20).relations().get(0);
        Relation result = resolver.resolve(graph, 5L, 6L, raw);
        assertThat(result.fromCallsTo()).isEqualTo("bác hoặc thím (phối ngẫu của người nam cùng thế hệ (chưa rõ thứ bậc) của cha)");
        assertThat(result.missingFacts()).contains("PARENT_SIBLING_ORDER_UNAVAILABLE");
        assertThat(result.basis()).isEqualTo("FAMILY_PATH");
        assertThat(result.type()).isEqualTo("AFFINITY");
    }

    @Test
    void missingOneSpouseTermCannotMakeTheOtherTermCertain() {
        vocabulary = KinshipVocabulary.CENTRAL;
        overrides = Map.of(KinshipTerm.MATERNAL_OLDER_SISTER_SPOUSE, "dượng");
        uncleFamily(ParentRole.MOTHER, Gender.FEMALE, ParentageKind.BIOLOGICAL);
        node(6, Gender.MALE);
        partnership(4, 6, RelationshipType.SPOUSE);
        FamilyGraphSnapshot graph = snapshot();
        Relation raw = family.calculate(graph, 5L, 6L, null, 20, 20).relations().get(0);
        Relation result = resolver.resolve(graph, 5L, 6L, raw);
        assertThat(result.fromCallsTo()).isEqualTo(raw.fromCallsTo());
        assertThat(result.missingFacts()).contains("PARENT_SIBLING_ORDER_UNAVAILABLE");
    }

    @Test
    void centralPresetKeepsDescriptionForUnspecifiedLocalSpouseConvention() {
        vocabulary = KinshipVocabulary.CENTRAL;
        uncleFamily(ParentRole.MOTHER, Gender.FEMALE, ParentageKind.BIOLOGICAL);
        statedOrder(false);
        node(6, Gender.MALE);
        partnership(4, 6, RelationshipType.SPOUSE);
        FamilyGraphSnapshot graph = snapshot();
        Relation raw = family.calculate(graph, 5L, 6L, null, 20, 20).relations().get(0);

        Relation result = resolver.resolve(graph, 5L, 6L, raw);

        assertThat(result.fromCallsTo()).isEqualTo(raw.fromCallsTo());
        assertThat(result.fromCallsTo()).doesNotContain("dượng");
    }

    @Test
    void familyCanChooseDuongForCentralSpouseConvention() {
        vocabulary = KinshipVocabulary.CENTRAL;
        overrides = Map.of(KinshipTerm.MATERNAL_YOUNGER_SISTER_SPOUSE, "dượng");
        uncleFamily(ParentRole.MOTHER, Gender.FEMALE, ParentageKind.BIOLOGICAL);
        statedOrder(false);
        node(6, Gender.MALE);
        partnership(4, 6, RelationshipType.SPOUSE);
        FamilyGraphSnapshot graph = snapshot();
        Relation raw = family.calculate(graph, 5L, 6L, null, 20, 20).relations().get(0);

        Relation result = resolver.resolve(graph, 5L, 6L, raw);

        assertThat(result.fromCallsTo()).startsWith("dượng (");
        assertThat(result.basis()).isEqualTo("FAMILY_PATH");
        assertThat(result.fromToDescription()).contains("phối ngẫu");
    }

    @Test
    void partnerOfUncleIsNotAutomaticallyCalledThim() {
        uncleFamily(ParentRole.FATHER, Gender.MALE, ParentageKind.BIOLOGICAL);
        statedOrder(false);
        node(6, Gender.FEMALE);
        partnership(4, 6, RelationshipType.PARTNER);
        FamilyGraphSnapshot graph = snapshot();
        Relation raw = family.calculate(graph, 5L, 6L, null, 20, 20).relations().get(0);

        Relation result = resolver.resolve(graph, 5L, 6L, raw);

        assertThat(result.fromCallsTo()).isEqualTo(raw.fromCallsTo());
        assertThat(result.fromCallsTo()).doesNotContain("thím");
    }

    @ParameterizedTest
    @EnumSource(
            value = Gender.class,
            names = {"MALE", "OTHER", "UNKNOWN"})
    void spousePresetDoesNotInventConventionalSpouseGender(Gender spouseGender) {
        uncleFamily(ParentRole.FATHER, Gender.MALE, ParentageKind.BIOLOGICAL);
        statedOrder(false);
        node(6, spouseGender);
        partnership(4, 6, RelationshipType.SPOUSE);
        FamilyGraphSnapshot graph = snapshot();
        Relation raw = family.calculate(graph, 5L, 6L, null, 20, 20).relations().get(0);

        Relation result = resolver.resolve(graph, 5L, 6L, raw);

        assertThat(result.fromCallsTo()).isEqualTo(raw.fromCallsTo());
        assertThat(result.fromCallsTo()).doesNotContain("thím");
        assertThat(result.basis()).isEqualTo("FAMILY_PATH");
    }

    @Test
    void olderNorthernAffinityUsesBacAndConInBothDirectionsWithoutChangingType() {
        juniorAddress = KinshipJuniorAddress.CON;
        uncleFamily(ParentRole.MOTHER, Gender.MALE, ParentageKind.BIOLOGICAL);
        statedOrder(true);
        node(6, Gender.FEMALE);
        partnership(4, 6, RelationshipType.SPOUSE);
        FamilyGraphSnapshot graph = snapshot();
        Relation forward = family.calculate(graph, 5L, 6L, null, 20, 20).relations().get(0);
        Relation reverse = family.calculate(graph, 6L, 5L, null, 20, 20).relations().get(0);

        Relation younger = resolver.resolve(graph, 5L, 6L, forward);
        Relation elder = resolver.resolve(graph, 6L, 5L, reverse);

        assertThat(younger.fromCallsTo()).isEqualTo("bác (phối ngẫu của anh của mẹ)");
        assertThat(younger.toCallsFrom()).isEqualTo("con");
        assertThat(elder.fromCallsTo()).isEqualTo("con");
        assertThat(elder.toCallsFrom()).isEqualTo(younger.fromCallsTo());
        assertThat(younger.type()).isEqualTo("AFFINITY");
        assertThat(elder.type()).isEqualTo("AFFINITY");
        assertThat(elder.fromToDescription()).isEqualTo("cháu qua phối ngẫu");
    }

    @Test
    void expiredAdoptiveAffinityKeepsHistoricalAndAdoptiveMeaning() {
        uncleFamily(ParentRole.FATHER, Gender.MALE, ParentageKind.BIOLOGICAL);
        statedOrder(false);
        node(6, Gender.FEMALE);
        partnership(4, 6, RelationshipType.SPOUSE);
        LocalDate start = LocalDate.of(1980, 1, 1);
        LocalDate end = LocalDate.of(2010, 1, 1);
        edges.set(
                2,
                new FamilyGraphSnapshot.Edge(
                        3L,
                        0,
                        3L,
                        5L,
                        RelationshipType.PARENT_CHILD,
                        ParentageKind.ADOPTIVE,
                        ParentRole.FATHER,
                        null,
                        null,
                        null,
                        exactBounds(start),
                        exactBounds(end)));
        FamilyGraphSnapshot graph = snapshot();
        Relation raw = family.calculate(graph, 5L, 6L, null, 20, 20).relations().get(0);

        Relation result = resolver.resolve(graph, 5L, 6L, raw);

        assertThat(result.fromCallsTo()).startsWith("thím (");
        assertThat(result.fromCallsTo()).contains("nuôi", "quan hệ lịch sử");
        assertThat(result.fromToDescription()).contains("nuôi", "quan hệ lịch sử");
        assertThat(result.basis()).isEqualTo("FAMILY_PATH");
        assertThat(result.temporalState()).isEqualTo("HISTORICAL");
        assertThat(result.paths()).isEqualTo(raw.paths());
        assertThat(family.calculate(graph, 5L, 6L, LocalDate.of(2020, 1, 1), 20, 20).relations())
                .isEmpty();
    }

    @Test
    void conflictingAffinityOrderBlocksEvenIdenticalExplicitSpouseTerms() {
        vocabulary = KinshipVocabulary.SOUTHERN;
        overrides =
                Map.of(
                        KinshipTerm.MATERNAL_OLDER_BROTHER_SPOUSE, "mợ",
                        KinshipTerm.MATERNAL_YOUNGER_BROTHER_SPOUSE, "mợ");
        uncleFamily(ParentRole.MOTHER, Gender.MALE, ParentageKind.BIOLOGICAL);
        birth(3, 1970);
        birth(4, 1980);
        statedOrder(true);
        node(6, Gender.FEMALE);
        partnership(4, 6, RelationshipType.SPOUSE);
        FamilyGraphSnapshot graph = snapshot();
        Relation raw = family.calculate(graph, 5L, 6L, null, 20, 20).relations().get(0);

        Relation result = resolver.resolve(graph, 5L, 6L, raw);

        assertThat(result.fromCallsTo()).isEqualTo(raw.fromCallsTo());
        assertThat(result.fromCallsTo()).doesNotContain("mợ");
        assertThat(result.missingFacts()).contains("ORDER_CONFLICT");
    }

    @Test
    void legacySnapshotConstructorKeepsDefaultVocabularyAndAddress() {
        uncleFamily(ParentRole.MOTHER, Gender.MALE, ParentageKind.BIOLOGICAL);
        statedOrder(true);
        FamilyGraphSnapshot graph =
                new FamilyGraphSnapshot(1L, 0, policy, nodes, edges, orders, false);
        Relation raw = blood.calculate(graph, 5L, 4L, 20, 20).relations().get(0);

        Relation result = resolver.resolve(graph, 5L, 4L, raw);

        assertThat(graph.vocabulary()).isEqualTo(KinshipVocabulary.NORTHERN);
        assertThat(graph.juniorAddress()).isEqualTo(KinshipJuniorAddress.CHAU);
        assertThat(graph.termOverrides()).isEmpty();
        assertThat(result.fromCallsTo()).isEqualTo("bác (anh của mẹ)");
        assertThat(result.toCallsFrom()).isEqualTo("cháu");
    }

    @ParameterizedTest
    @CsvSource({
        "NORTHERN, MALE, MALE, bố chồng, con dâu",
        "NORTHERN, FEMALE, MALE, mẹ chồng, con dâu",
        "NORTHERN, MALE, FEMALE, bố vợ, con rể",
        "NORTHERN, FEMALE, FEMALE, mẹ vợ, con rể",
        "CENTRAL, MALE, MALE, ba chồng, con dâu",
        "CENTRAL, FEMALE, MALE, mẹ chồng, con dâu",
        "CENTRAL, MALE, FEMALE, ba vợ, con rể",
        "CENTRAL, FEMALE, FEMALE, mẹ vợ, con rể",
        "SOUTHERN, MALE, MALE, ba chồng, con dâu",
        "SOUTHERN, FEMALE, MALE, má chồng, con dâu",
        "SOUTHERN, MALE, FEMALE, ba vợ, con rể",
        "SOUTHERN, FEMALE, FEMALE, má vợ, con rể"
    })
    void parentInLawResolvesAccordingToRegionalVocabulary(
            KinshipVocabulary selectedVocabulary,
            Gender parentGender,
            Gender spouseGender,
            String expectedParentTitle,
            String expectedChildTitle) {
        vocabulary = selectedVocabulary;
        node(1, parentGender);
        node(2, spouseGender);
        Gender childInLawGender = spouseGender == Gender.MALE ? Gender.FEMALE : Gender.MALE;
        node(3, childInLawGender);
        edges.add(parentEdge(1, 1, 2,
                parentGender == Gender.MALE ? ParentRole.FATHER : ParentRole.MOTHER,
                ParentageKind.BIOLOGICAL));
        partnership(2, 3, RelationshipType.SPOUSE);

        FamilyGraphSnapshot graph = snapshot();
        Relation forward = family.calculate(graph, 3L, 1L, null, 20, 20).relations().get(0);
        Relation resolvedForward = resolver.resolve(graph, 3L, 1L, forward);
        assertThat(resolvedForward.fromCallsTo()).isEqualTo(expectedParentTitle);
        assertThat(resolvedForward.toCallsFrom()).isEqualTo(expectedChildTitle);

        Relation reverse = family.calculate(graph, 1L, 3L, null, 20, 20).relations().get(0);
        Relation resolvedReverse = resolver.resolve(graph, 1L, 3L, reverse);
        assertThat(resolvedReverse.fromCallsTo()).isEqualTo(expectedChildTitle);
        assertThat(resolvedReverse.toCallsFrom()).isEqualTo(expectedParentTitle);
    }

    private Relation resolveBlood(long from, long to) {
        FamilyGraphSnapshot graph = snapshot();
        return resolver.resolve(
                graph, from, to, blood.calculate(graph, from, to, 20, 20).relations().get(0));
    }

    @Test
    void expandedDirectLineAndPeerOverridesKeepStructuralDescriptions() {
        node(1, Gender.MALE); node(2, Gender.MALE); node(3, Gender.MALE); node(4, Gender.FEMALE);
        edges.add(parentEdge(1, 1, 2, ParentRole.FATHER, ParentageKind.BIOLOGICAL));
        edges.add(parentEdge(2, 2, 3, ParentRole.FATHER, ParentageKind.BIOLOGICAL));
        edges.add(parentEdge(3, 3, 4, ParentRole.FATHER, ParentageKind.BIOLOGICAL));
        overrides = Map.of(KinshipTerm.FATHER, "ba", KinshipTerm.PATERNAL_GRANDFATHER, "ông nội yêu",
                KinshipTerm.GREAT_GRANDFATHER, "cố", KinshipTerm.DAUGHTER, "con gái",
                KinshipTerm.GRANDCHILD, "cháu yêu", KinshipTerm.GREAT_GRANDCHILD, "chắt yêu");
        assertThat(resolveBlood(4, 3).fromCallsTo()).isEqualTo("ba");
        assertThat(resolveBlood(4, 3).toCallsFrom()).isEqualTo("con gái");
        assertThat(resolveBlood(4, 2).fromCallsTo()).isEqualTo("ông nội yêu");
        assertThat(resolveBlood(4, 2).toCallsFrom()).isEqualTo("cháu yêu");
        assertThat(resolveBlood(4, 1).fromCallsTo()).isEqualTo("cố nội");
        assertThat(resolveBlood(4, 1).toCallsFrom()).isEqualTo("chắt yêu");
        assertThat(resolveBlood(4, 3).fromToDescription()).isEqualTo("cha");
        assertThat(resolveBlood(1, 4).fromCallsTo()).isEqualTo("chắt yêu");
    }

    @Test
    void siblingAndCousinOverridesRequireProvenOrder() {
        uncleFamily(ParentRole.FATHER, Gender.MALE, ParentageKind.BIOLOGICAL);
        node(6, Gender.MALE);
        edges.add(parentEdge(4, 4, 6, ParentRole.FATHER, ParentageKind.BIOLOGICAL));
        overrides = Map.of(KinshipTerm.OLDER_BROTHER, "anh Hai",
                KinshipTerm.YOUNGER_BROTHER, "em Út", KinshipTerm.COUSIN_OLDER_BROTHER, "anh họ Hai",
                KinshipTerm.COUSIN_YOUNGER_SISTER, "em họ Út");
        assertThat(resolveBlood(3, 4).fromCallsTo()).doesNotContain("anh Hai", "em Út");
        statedOrder(true);
        assertThat(resolveBlood(3, 4).fromCallsTo()).startsWith("anh Hai");
        assertThat(resolveBlood(4, 3).fromCallsTo()).startsWith("em Út");
        assertThat(resolveBlood(5, 6).fromCallsTo()).isEqualTo("anh họ Hai");
        assertThat(resolveBlood(6, 5).fromCallsTo()).isEqualTo("em họ Út");
        policy = KinshipPolicy.DESCRIPTIVE;
        assertThat(resolveBlood(5, 6).fromCallsTo()).doesNotContain("anh họ Hai");
    }

    @Test
    void marriageAndSiblingInLawOverridesKeepOriginalDescriptions() {
        uncleFamily(ParentRole.FATHER, Gender.MALE, ParentageKind.BIOLOGICAL);
        node(6, Gender.FEMALE);
        partnership(4, 6, RelationshipType.SPOUSE);
        statedOrder(true);
        overrides = Map.of(KinshipTerm.WIFE, "mình", KinshipTerm.HUSBAND, "ông xã",
                KinshipTerm.OLDER_BROTHER_WIFE, "chị dâu Hai", KinshipTerm.HUSBAND_YOUNGER_BROTHER, "chú Út");
        FamilyGraphSnapshot graph = snapshot();
        Relation married = family.calculate(graph, 4L, 6L, null, 20, 20).relations().stream()
                .filter(r -> r.type().equals("PARTNERSHIP")).findFirst().orElseThrow();
        Relation result = resolver.resolve(graph, 4L, 6L, married);
        assertThat(result.fromCallsTo()).isEqualTo("mình");
        assertThat(result.toCallsFrom()).isEqualTo("ông xã");
        assertThat(result.fromToDescription()).isEqualTo("vợ");
        Relation inlaw = family.calculate(graph, 3L, 6L, null, 20, 20).relations().stream()
                .filter(r -> r.type().equals("AFFINITY")).findFirst().orElseThrow();
        assertThat(inlaw.fromCallsTo()).isEqualTo("chị dâu Hai");
        assertThat(inlaw.toCallsFrom()).isEqualTo("chú Út");
        assertThat(inlaw.fromToDescription()).isEqualTo("vợ của anh");
        Relation reversed = family.calculate(graph, 6L, 3L, null, 20, 20).relations().stream()
                .filter(r -> r.type().equals("AFFINITY")).findFirst().orElseThrow();
        assertThat(reversed.fromCallsTo()).isEqualTo(inlaw.toCallsFrom());
        assertThat(reversed.toCallsFrom()).isEqualTo(inlaw.fromCallsTo());
    }


    private FamilyGraphSnapshot snapshot() {
        return new FamilyGraphSnapshot(
                1L, 0, policy, vocabulary, juniorAddress, overrides, nodes, edges, orders, false);
    }

    private void uncleFamily(ParentRole side, Gender gender, ParentageKind kind) {
        node(1, Gender.MALE);
        node(3, side == ParentRole.MOTHER ? Gender.FEMALE : Gender.MALE);
        node(4, gender);
        node(5, Gender.FEMALE);
        edges.add(parentEdge(1, 1, 3, ParentRole.FATHER, kind));
        edges.add(parentEdge(2, 1, 4, ParentRole.FATHER, kind));
        edges.add(parentEdge(3, 3, 5, side, kind));
    }

    private FamilyGraphSnapshot.Edge parentEdge(
            long id, long parent, long child, ParentRole role, ParentageKind kind) {
        return new FamilyGraphSnapshot.Edge(
                id,
                0,
                parent,
                child,
                RelationshipType.PARENT_CHILD,
                kind,
                role,
                null,
                null,
                null,
                null,
                null);
    }

    private void partnership(long a, long b, RelationshipType type) {
        edges.add(
                new FamilyGraphSnapshot.Edge(
                        (long) edges.size() + 1,
                        0,
                        a,
                        b,
                        type,
                        null,
                        null,
                        PartnershipState.ACTIVE,
                        "test",
                        null,
                        null,
                        null));
    }

    private void statedOrder(boolean relativeOlder) {
        orders.add(
                new FamilyGraphSnapshot.Order(
                        1L, relativeOlder ? 4L : 3L, relativeOlder ? 3L : 4L));
    }

    private void node(long id, Gender gender) {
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

    private void birth(long id, int year) {
        LocalDate date = LocalDate.of(year, 1, 1);
        FamilyGraphSnapshot.Node old = nodes.get(id);
        nodes.put(
                id,
                new FamilyGraphSnapshot.Node(
                        id,
                        old.fullName(),
                        old.gender(),
                        old.lifeStatus(),
                        year,
                        date,
                        date,
                        null,
                        null,
                        false,
                        null));
    }

    private static String description(ParentRole side, Gender gender, boolean older) {
        String sibling = older ? gender == Gender.MALE ? "anh" : "chị" : "em";
        return sibling + " của " + (side == ParentRole.FATHER ? "cha" : "mẹ");
    }

    private static String neutralDescription(ParentRole side) {
        return "người cùng thế hệ (chưa rõ thứ bậc) của " + (side == ParentRole.FATHER ? "cha" : "mẹ");
    }

    private static FamilyGraphSnapshot.Bounds exactBounds(LocalDate date) {
        return new FamilyGraphSnapshot.Bounds(
                GenealogyCalendar.SOLAR, DatePrecision.DAY, DateQualifier.EXACT, date, date);
    }
}
