package com.company.project.module.familytree.support.kinship;

import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.KinshipJuniorAddress;
import com.company.project.module.familytree.enums.KinshipPolicy;
import com.company.project.module.familytree.enums.KinshipTerm;
import com.company.project.module.familytree.enums.KinshipVocabulary;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.model.FamilyGraphSnapshot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class KinshipCustomTermsDecisionBoundaryTest {

    @Test
    void descriptivePolicyNeverAppliesConfiguredOverrides() {
        var graph = graph(KinshipPolicy.DESCRIPTIVE, Map.of(KinshipTerm.FATHER, "ba"));

        assertThat(KinshipCustomTerms.word(graph, KinshipTerm.FATHER, "cha")).isEqualTo("cha");
        assertThat(KinshipCustomTerms.word(graph, null, "fallback")).isEqualTo("fallback");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 5, 6})
    void unsupportedAncestorGenerationKeepsStructuralFallback(int generations) {
        var graph = graph(KinshipPolicy.PARENT_ORDER, Map.of(KinshipTerm.FATHER, "ba"));
        var roles = new KinshipProofReader.DirectLineRoles(ParentRole.FATHER, ParentRole.FATHER);

        assertThat(KinshipCustomTerms.ancestor(graph, generations, roles, "ancestor"))
                .isEqualTo("ancestor");
    }

    @ParameterizedTest
    @ValueSource(strings = {"UNKNOWN_ANCESTOR", "UNKNOWN_BRANCH"})
    void unknownDirectLineRolesDoNotInventSideSpecificTerms(String scenario) {
        var graph = graph(KinshipPolicy.PARENT_ORDER, Map.of(
                KinshipTerm.FATHER, "ba",
                KinshipTerm.PATERNAL_GRANDFATHER, "ông nội riêng"));
        var roles = scenario.equals("UNKNOWN_ANCESTOR")
                ? new KinshipProofReader.DirectLineRoles(ParentRole.FATHER, ParentRole.UNSPECIFIED)
                : new KinshipProofReader.DirectLineRoles(ParentRole.UNSPECIFIED, ParentRole.FATHER);

        String result = KinshipCustomTerms.ancestor(graph, 2, roles, "ông");

        assertThat(result).isEqualTo("ông");
    }

    @Test
    void higherAncestorOverrideAddsOnlyProvenFamilySide() {
        var graph = graph(KinshipPolicy.PARENT_ORDER, Map.of(
                KinshipTerm.GREAT_GRANDFATHER, "cụ riêng"));
        var paternal = new KinshipProofReader.DirectLineRoles(ParentRole.FATHER, ParentRole.FATHER);
        var maternal = new KinshipProofReader.DirectLineRoles(ParentRole.MOTHER, ParentRole.FATHER);
        var unknown = new KinshipProofReader.DirectLineRoles(ParentRole.UNSPECIFIED, ParentRole.FATHER);

        assertThat(KinshipCustomTerms.ancestor(graph, 3, paternal, "cụ")).isEqualTo("cụ riêng nội");
        assertThat(KinshipCustomTerms.ancestor(graph, 3, maternal, "cụ")).isEqualTo("cụ riêng ngoại");
        assertThat(KinshipCustomTerms.ancestor(graph, 3, unknown, "cụ")).isEqualTo("cụ riêng");
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5, 6})
    void descendantOverridesUseOnlySupportedGenerationVocabulary(int generations) {
        var graph = graph(KinshipPolicy.PARENT_ORDER, Map.of(
                KinshipTerm.CHILD, "con chung",
                KinshipTerm.SON, "con trai riêng",
                KinshipTerm.GRANDCHILD, "cháu riêng",
                KinshipTerm.GREAT_GRANDCHILD, "chắt riêng",
                KinshipTerm.GREAT_GREAT_GRANDCHILD, "chút riêng",
                KinshipTerm.GREAT_GREAT_GREAT_GRANDCHILD, "chít riêng"));

        String result = KinshipCustomTerms.descendant(graph, generations, Gender.MALE, "fallback");

        String expected = switch (generations) {
            case 1 -> "con trai riêng";
            case 2 -> "cháu riêng";
            case 3 -> "chắt riêng";
            case 4 -> "chút riêng";
            case 5 -> "chít riêng";
            default -> "fallback";
        };
        assertThat(result).isEqualTo(expected);
    }

    @Test
    void firstGenerationUnknownGenderFallsBackThroughGenericChildTerm() {
        var graph = graph(KinshipPolicy.PARENT_ORDER, Map.of(KinshipTerm.CHILD, "con riêng"));

        assertThat(KinshipCustomTerms.descendant(graph, 1, Gender.UNKNOWN, "con"))
                .isEqualTo("con riêng");
    }

    @ParameterizedTest
    @ValueSource(strings = {"UNKNOWN_GENDER", "UNKNOWN_ORDER", "CONFLICT_ORDER"})
    void peerTermRequiresBothBinaryGenderAndProvenOrder(String scenario) {
        Gender gender = scenario.equals("UNKNOWN_GENDER") ? Gender.UNKNOWN : Gender.MALE;
        RelativeOrder order = switch (scenario) {
            case "UNKNOWN_ORDER" -> RelativeOrder.UNKNOWN;
            case "CONFLICT_ORDER" -> RelativeOrder.CONFLICT;
            default -> RelativeOrder.OLDER;
        };

        assertThat(KinshipCustomTerms.peerTerm(gender, order, "COUSIN_")).isNull();
    }

    @Test
    void peerAndCousinOverridesStayDistinct() {
        var graph = graph(KinshipPolicy.PARENT_ORDER, Map.of(
                KinshipTerm.OLDER_BROTHER, "anh riêng",
                KinshipTerm.COUSIN_OLDER_BROTHER, "anh họ riêng"));

        assertThat(KinshipCustomTerms.peer(graph, Gender.MALE, RelativeOrder.OLDER, false))
                .isEqualTo("anh riêng");
        assertThat(KinshipCustomTerms.peer(graph, Gender.MALE, RelativeOrder.OLDER, true))
                .isEqualTo("anh họ riêng");
    }

    @ParameterizedTest
    @ValueSource(strings = {"UNKNOWN_PARENT", "UNKNOWN_SPOUSE"})
    void parentInLawNeedsKnownParentAndSpouseGender(String scenario) {
        var graph = graph(KinshipPolicy.PARENT_ORDER, Map.of(KinshipTerm.HUSBAND_FATHER, "ba chồng riêng"));
        Gender parent = scenario.equals("UNKNOWN_PARENT") ? Gender.UNKNOWN : Gender.MALE;
        Gender spouse = scenario.equals("UNKNOWN_SPOUSE") ? Gender.UNKNOWN : Gender.MALE;

        assertThat(KinshipCustomTerms.parentInLaw(graph, parent, spouse, "cha mẹ bên phối ngẫu"))
                .isEqualTo("cha mẹ bên phối ngẫu");
    }

    @Test
    void childInLawAndPartnerOnlyApplyGenderSpecificTermsWhenKnown() {
        var graph = graph(KinshipPolicy.PARENT_ORDER, Map.of(
                KinshipTerm.SON_IN_LAW, "rể riêng",
                KinshipTerm.GRANDDAUGHTER_IN_LAW, "cháu dâu riêng",
                KinshipTerm.HUSBAND, "chồng riêng",
                KinshipTerm.WIFE, "vợ riêng",
                KinshipTerm.PARTNER, "bạn đời riêng"));

        assertThat(KinshipCustomTerms.childInLaw(graph, Gender.MALE, false, "rể"))
                .isEqualTo("rể riêng");
        assertThat(KinshipCustomTerms.childInLaw(graph, Gender.FEMALE, true, "cháu dâu"))
                .isEqualTo("cháu dâu riêng");
        assertThat(KinshipCustomTerms.childInLaw(graph, Gender.UNKNOWN, false, "phối ngẫu của con"))
                .isEqualTo("phối ngẫu của con");
        assertThat(KinshipCustomTerms.partner(graph, Gender.MALE, false, "chồng"))
                .isEqualTo("chồng riêng");
        assertThat(KinshipCustomTerms.partner(graph, Gender.FEMALE, false, "vợ"))
                .isEqualTo("vợ riêng");
        assertThat(KinshipCustomTerms.partner(graph, Gender.UNKNOWN, false, "phối ngẫu"))
                .isEqualTo("phối ngẫu");
        assertThat(KinshipCustomTerms.partner(graph, Gender.UNKNOWN, true, "bạn đời"))
                .isEqualTo("bạn đời riêng");
    }

    private FamilyGraphSnapshot graph(KinshipPolicy policy, Map<KinshipTerm, String> overrides) {
        return new FamilyGraphSnapshot(
                1L, 0, policy, KinshipVocabulary.NORTHERN, KinshipJuniorAddress.CHAU,
                overrides, Map.of(), List.of(), List.of(), false);
    }
}
