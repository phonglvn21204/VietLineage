package com.company.project.module.familytree.support.kinship;

import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.KinshipJuniorAddress;
import com.company.project.module.familytree.enums.KinshipPolicy;
import com.company.project.module.familytree.enums.KinshipTerm;
import com.company.project.module.familytree.enums.KinshipVocabulary;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.model.FamilyGraphSnapshot;
import com.company.project.module.familytree.support.kinship.KinshipProofReader.DirectLineRoles;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;

class KinshipVocabularyBoundaryTest {
    @ParameterizedTest
    @CsvSource({"NORTHERN,1,FATHER,UNSPECIFIED,cha", "NORTHERN,1,MOTHER,UNSPECIFIED,mẹ", "SOUTHERN,1,UNSPECIFIED,UNSPECIFIED,cha/mẹ",
            "NORTHERN,2,UNSPECIFIED,FATHER,ông/bà nội", "SOUTHERN,2,MOTHER,MOTHER,bà ngoại",
            "NORTHERN,3,FATHER,FATHER,cụ ông nội", "NORTHERN,3,MOTHER,MOTHER,cụ bà ngoại", "NORTHERN,3,UNSPECIFIED,UNSPECIFIED,cụ",
            "SOUTHERN,3,FATHER,FATHER,ông cố nội", "SOUTHERN,3,MOTHER,MOTHER,bà cố ngoại", "SOUTHERN,3,UNSPECIFIED,UNSPECIFIED,cố",
            "NORTHERN,4,FATHER,FATHER,kỵ ông nội", "NORTHERN,4,MOTHER,MOTHER,kỵ bà ngoại", "NORTHERN,4,UNSPECIFIED,UNSPECIFIED,kỵ",
            "SOUTHERN,4,FATHER,FATHER,ông sơ nội", "SOUTHERN,4,MOTHER,MOTHER,bà sơ ngoại", "SOUTHERN,4,UNSPECIFIED,UNSPECIFIED,sơ",
            "CENTRAL,5,UNSPECIFIED,FATHER,tổ tiên bên nội", "NORTHERN,6,UNSPECIFIED,MOTHER,tổ tiên bên ngoại", "SOUTHERN,5,UNSPECIFIED,UNSPECIFIED,tổ tiên"})
    void ancestorLabelsRetainRecordedRoleRegionAndBranchWithoutGuessingUnknownRoles(KinshipVocabulary vocabulary,
            int generation, ParentRole ancestor, ParentRole branch, String expected) {
        assertThat(KinshipVocabularyTerms.ancestorTitle(vocabulary, generation, new DirectLineRoles(branch, ancestor))).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"NORTHERN,MALE,MALE,bố chồng", "NORTHERN,FEMALE,MALE,mẹ chồng", "NORTHERN,MALE,FEMALE,bố vợ", "NORTHERN,FEMALE,FEMALE,mẹ vợ",
            "NORTHERN,MALE,UNKNOWN,bố của phối ngẫu", "NORTHERN,FEMALE,UNKNOWN,mẹ của phối ngẫu",
            "SOUTHERN,MALE,MALE,ba chồng", "SOUTHERN,FEMALE,MALE,má chồng", "SOUTHERN,MALE,FEMALE,ba vợ", "SOUTHERN,FEMALE,FEMALE,má vợ",
            "SOUTHERN,MALE,UNKNOWN,ba của phối ngẫu", "SOUTHERN,FEMALE,UNKNOWN,má của phối ngẫu",
            "CENTRAL,MALE,MALE,ba chồng", "CENTRAL,FEMALE,MALE,mẹ chồng", "CENTRAL,MALE,FEMALE,ba vợ", "CENTRAL,FEMALE,FEMALE,mẹ vợ",
            "CENTRAL,MALE,UNKNOWN,ba của phối ngẫu", "CENTRAL,FEMALE,UNKNOWN,mẹ của phối ngẫu",
            "NORTHERN,UNKNOWN,MALE,cha/mẹ của chồng", "SOUTHERN,UNKNOWN,FEMALE,cha/mẹ của vợ", "CENTRAL,UNKNOWN,UNKNOWN,cha/mẹ của phối ngẫu"})
    void parentInLawLabelsRetainUnknownParentOrSpouseGender(KinshipVocabulary vocabulary, Gender parent,
            Gender spouse, String expected) {
        assertThat(KinshipVocabularyTerms.parentInLawTitle(vocabulary, parent, spouse)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource(value = {"DESCRIPTIVE,PATERNAL,MALE,NULL", "PARENT_ORDER,UNKNOWN,MALE,NULL", "PARENT_ORDER,PATERNAL,UNKNOWN,NULL",
            "PARENT_ORDER,MATERNAL,FEMALE,bác hoặc dì"}, nullValues = "NULL")
    void aFamilyTitleRequiresThePolicySideAndGenderNeededToChooseIt(KinshipPolicy policy, String side,
            Gender gender, String expected) {
        var graph = graph(policy, KinshipVocabulary.NORTHERN, Map.of());
        var context = context(side, gender, RelativeOrder.UNKNOWN);
        assertThat(KinshipVocabularyTerms.selectParentSiblingTitle(graph, context)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource(value = {"NORTHERN,1,false,bác họ hoặc cô họ", "NORTHERN,2,true,bà bác họ hoặc bà cô họ", "NORTHERN,2,false,bà bác hoặc bà cô",
            "NORTHERN,3,true,cụ bà họ", "SOUTHERN,4,false,bà sơ họ", "NORTHERN,5,true,NULL"}, nullValues = "NULL")
    void collateralLabelsQualifyEveryAlternativeAndDoNotInventADeepDirectAncestryTitle(KinshipVocabulary vocabulary,
            int generations, boolean cousins, String expected) {
        assertThat(KinshipVocabularyTerms.collateralTitle(graph(KinshipPolicy.PARENT_ORDER, vocabulary, Map.of()),
                context("PATERNAL", Gender.FEMALE, RelativeOrder.UNKNOWN), generations, cousins)).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"neither", "only-older", "only-younger", "both-same", "both-different", "conflict"})
    void customSpouseLabelsNeedBothAlternativesWhenRelativeOrderIsUnknown(String choice) {
        Map<KinshipTerm, String> overrides = switch (choice) {
            case "only-older" -> Map.of(KinshipTerm.PATERNAL_OLDER_SISTER_SPOUSE, "vai lớn");
            case "only-younger" -> Map.of(KinshipTerm.PATERNAL_YOUNGER_SISTER_SPOUSE, "vai nhỏ");
            case "both-same", "conflict" -> Map.of(KinshipTerm.PATERNAL_OLDER_SISTER_SPOUSE, "vai chung", KinshipTerm.PATERNAL_YOUNGER_SISTER_SPOUSE, "vai chung");
            case "both-different" -> Map.of(KinshipTerm.PATERNAL_OLDER_SISTER_SPOUSE, "vai lớn", KinshipTerm.PATERNAL_YOUNGER_SISTER_SPOUSE, "vai nhỏ");
            default -> Map.of();
        };
        var graph = graph(KinshipPolicy.PARENT_ORDER, KinshipVocabulary.CENTRAL, overrides);
        String expected = choice.equals("both-same") ? "vai chung" : choice.equals("both-different") ? "vai lớn hoặc vai nhỏ" : null;
        assertThat(KinshipVocabularyTerms.selectParentSiblingSpouseTitle(graph,
                context("PATERNAL", Gender.FEMALE, choice.equals("conflict") ? RelativeOrder.CONFLICT : RelativeOrder.UNKNOWN),
                Gender.MALE)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource(value = {"MALE,FEMALE,bác", "MALE,MALE,NULL", "FEMALE,FEMALE,NULL", "FEMALE,MALE,bác"}, nullValues = "NULL")
    void conventionalSpouseLabelsDoNotGuessAnUnconfiguredFamilyUsage(Gender sibling, Gender spouse, String expected) {
        assertThat(KinshipVocabularyTerms.selectParentSiblingSpouseTitle(graph(KinshipPolicy.PARENT_ORDER, KinshipVocabulary.NORTHERN, Map.of()),
                context("PATERNAL", sibling, RelativeOrder.OLDER), spouse)).isEqualTo(expected);
    }

    private ParentSiblingContext context(String side, Gender gender, RelativeOrder order) {
        return new ParentSiblingContext(1L, 2L, 3L, side, gender, order);
    }

    private FamilyGraphSnapshot graph(KinshipPolicy policy, KinshipVocabulary vocabulary, Map<KinshipTerm, String> overrides) {
        return new FamilyGraphSnapshot(1L, 0, policy, vocabulary, KinshipJuniorAddress.CHAU, overrides, Map.of(), List.of(), List.of(), false);
    }
}
