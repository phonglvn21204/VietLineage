package com.company.project.module.familytree.validator;

import com.company.project.common.exception.BadRequestException;
import com.company.project.module.familytree.dto.request.MemberSearchRequest;
import com.company.project.module.familytree.enums.GraphDirection;
import com.company.project.module.familytree.exception.GenealogyException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NavigationAndSearchBoundaryTest {
    @ParameterizedTest
    @CsvSource(value = {"NULL,ok,1", "0,ok,1", "1,NULL,1", "1,'',1", "1,ok,0", "1,ok,31"}, nullValues = "NULL")
    void navigationInvitationRequiresAMemberLabelAndBoundedLifetime(Long member, String label, int days) {
        assertThatThrownBy(() -> TreeNavigationLinkValidator.invitation(member, label, days)).isInstanceOf(GenealogyException.class);
    }

    @Test
    void navigationListsAndCodesAreBoundedAndCannotContainAbsentIdentifiers() {
        assertThatCode(() -> TreeNavigationLinkValidator.invitation(1L, "x".repeat(80), 30)).doesNotThrowAnyException();
        assertThatThrownBy(() -> TreeNavigationLinkValidator.invitation(1L, "x".repeat(81), 1)).isInstanceOf(GenealogyException.class);
        for (List<Long> ids : Arrays.asList(null, List.<Long>of(), Collections.nCopies(1001, 1L), Arrays.asList(1L, null), List.of(0L), List.of(-1L))) {
            assertThatThrownBy(() -> TreeNavigationLinkValidator.memberIds(ids)).isInstanceOf(GenealogyException.class);
        }
        assertThatCode(() -> TreeNavigationLinkValidator.memberIds(List.of(1L, Long.MAX_VALUE))).doesNotThrowAnyException();
        assertThat(TreeNavigationLinkValidator.code(null)).isFalse();
        assertThat(TreeNavigationLinkValidator.code("TNL-" + "A".repeat(32))).isTrue();
        assertThat(TreeNavigationLinkValidator.code("TNL-" + "a".repeat(32))).isFalse();
    }

    @ParameterizedTest
    @CsvSource(value = {"NULL,1", "0,1", "1,NULL", "1,0"}, nullValues = "NULL")
    void navigationAcceptanceNeedsBothPositiveScopes(Long tree, Long focus) {
        assertThatThrownBy(() -> TreeNavigationLinkValidator.acceptance(tree, focus)).isInstanceOf(GenealogyException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"DIRECTION_WITHOUT_PERSON", "RELATION_WITHOUT_PERSON", "PERSON_WITHOUT_FILTER", "BOTH_FILTERS", "FAMILY_DIRECTION",
            "GENERATION_START_WITHOUT_ROOT", "GENERATION_END_WITHOUT_ROOT", "ROOT_WITHOUT_BOUNDS", "REVERSED_GENERATIONS"})
    void graphSearchRejectsAmbiguousOrIncompleteFilters(String scenario) {
        var request = new MemberSearchRequest();
        switch (scenario) {
            case "DIRECTION_WITHOUT_PERSON" -> request.setDirection(GraphDirection.ANCESTORS);
            case "RELATION_WITHOUT_PERSON" -> request.setRelationType("PARENT");
            case "PERSON_WITHOUT_FILTER" -> request.setReferenceMemberId(1L);
            case "BOTH_FILTERS" -> {
                request.setReferenceMemberId(1L);
                request.setDirection(GraphDirection.ANCESTORS);
                request.setRelationType("PARENT");
            }
            case "FAMILY_DIRECTION" -> {
                request.setReferenceMemberId(1L);
                request.setDirection(GraphDirection.FAMILY);
            }
            case "GENERATION_START_WITHOUT_ROOT" -> request.setGenerationFrom(0);
            case "GENERATION_END_WITHOUT_ROOT" -> request.setGenerationTo(1);
            case "ROOT_WITHOUT_BOUNDS" -> request.setRootMemberId(1L);
            case "REVERSED_GENERATIONS" -> {
                request.setRootMemberId(1L);
                request.setGenerationFrom(2);
                request.setGenerationTo(1);
            }
            default -> throw new IllegalArgumentException(scenario);
        }
        assertThatThrownBy(() -> MemberSearchQueryValidator.validateGraphFilters(request)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void searchTokenAndDateRangesKeepTheirInclusiveBoundaries() {
        var request = new MemberSearchRequest();
        request.setQ("a b c d e f g h");
        request.setBirthYearFrom(1900);
        request.setBirthYearTo(1900);
        assertThatCode(() -> MemberSearchQueryValidator.validateQuery(request)).doesNotThrowAnyException();
        request.setQ("a b c d e f g h i");
        assertThatThrownBy(() -> MemberSearchQueryValidator.validateQuery(request)).isInstanceOf(BadRequestException.class);
        request.setQ("");
        request.setBirthYearTo(1899);
        assertThatThrownBy(() -> MemberSearchQueryValidator.validateQuery(request)).isInstanceOf(BadRequestException.class);
        request.setReferenceMemberId(1L);
        request.setRelationType("PARENT");
        request.setRootMemberId(1L);
        request.setGenerationFrom(0);
        assertThatCode(() -> MemberSearchQueryValidator.validateGraphFilters(request)).doesNotThrowAnyException();
        request.setPage(Integer.MAX_VALUE);
        request.setSize(100);
        assertThatThrownBy(() -> MemberSearchQueryValidator.validatePaging(request)).isInstanceOf(BadRequestException.class);
    }
}
