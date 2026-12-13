package com.company.project.module.familytree.support;

import com.company.project.module.familytree.enums.DatePrecision;
import com.company.project.module.familytree.enums.DateQualifier;
import com.company.project.module.familytree.enums.DuplicateMatchSignal;
import com.company.project.module.familytree.enums.DuplicateMatchWarning;
import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.GenealogyCalendar;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.model.FamilyGraphSnapshot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDate;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class MemberDuplicateMatcherDecisionBoundaryTest {
    private final MemberDuplicateMatcher matcher = new MemberDuplicateMatcher();

    @ParameterizedTest
    @ValueSource(strings = {"NON_SOLAR", "NON_EXACT", "MISSING_EARLIEST", "MISSING_LATEST", "MULTI_DAY", "MULTI_YEAR"})
    void malformedOrNonExactBirthBoundsDoNotBecomePositiveEvidence(String scenario) {
        FamilyGraphSnapshot.Bounds sourceBirth = switch (scenario) {
            case "NON_SOLAR" -> bounds(GenealogyCalendar.LUNAR, DateQualifier.EXACT,
                    LocalDate.of(1900, 1, 1), LocalDate.of(1900, 1, 1));
            case "NON_EXACT" -> bounds(GenealogyCalendar.SOLAR, DateQualifier.APPROXIMATE,
                    LocalDate.of(1900, 1, 1), LocalDate.of(1900, 12, 31));
            case "MISSING_EARLIEST" -> bounds(GenealogyCalendar.SOLAR, DateQualifier.EXACT,
                    null, LocalDate.of(1900, 1, 1));
            case "MISSING_LATEST" -> bounds(GenealogyCalendar.SOLAR, DateQualifier.EXACT,
                    LocalDate.of(1900, 1, 1), null);
            case "MULTI_DAY" -> bounds(GenealogyCalendar.SOLAR, DateQualifier.EXACT,
                    LocalDate.of(1900, 1, 1), LocalDate.of(1900, 1, 2));
            case "MULTI_YEAR" -> bounds(GenealogyCalendar.SOLAR, DateQualifier.EXACT,
                    LocalDate.of(1900, 1, 1), LocalDate.of(1901, 1, 1));
            default -> throw new IllegalArgumentException(scenario);
        };
        var source = profile("test an", Gender.MALE, sourceBirth, null, Set.of(), Set.of(77L));
        var candidate = profile("test an", Gender.MALE,
                exact(LocalDate.of(1900, 1, 1)), null, Set.of(), Set.of(77L));

        var match = matcher.match(source, candidate, false).orElseThrow();

        assertThat(match.signals())
                .contains(DuplicateMatchSignal.NORMALIZED_FULL_NAME_MATCH, DuplicateMatchSignal.SHARED_PARTNER)
                .doesNotContain(DuplicateMatchSignal.BIRTH_DATE_MATCH);
        if (scenario.equals("MULTI_DAY")) {
            assertThat(match.signals()).contains(DuplicateMatchSignal.BIRTH_YEAR_MATCH);
            assertThat(match.warnings()).contains(DuplicateMatchWarning.PARTIAL_BIRTH_DATE_ONLY);
        } else {
            assertThat(match.signals()).doesNotContain(DuplicateMatchSignal.BIRTH_YEAR_MATCH);
        }
        assertThat(match.warnings()).contains(
                DuplicateMatchWarning.MANUAL_REVIEW_REQUIRED,
                DuplicateMatchWarning.SHARED_FAMILY_IS_NOT_IDENTITY);
    }

    @Test
    void reverseOrderedBirthAndDeathRangesReportBothConflicts() {
        var parent = new MemberDuplicateMatcher.Parent(99L, ParentageKind.BIOLOGICAL, ParentRole.FATHER);
        var later = profile("test an", Gender.MALE,
                exact(LocalDate.of(1910, 1, 1)), exact(LocalDate.of(1990, 1, 1)),
                Set.of(parent), Set.of());
        var earlier = profile("test an", Gender.MALE,
                exact(LocalDate.of(1900, 1, 1)), exact(LocalDate.of(1980, 1, 1)),
                Set.of(parent), Set.of());

        var match = matcher.match(later, earlier, false).orElseThrow();

        assertThat(match.warnings()).contains(
                DuplicateMatchWarning.BIRTH_DATE_CONFLICT,
                DuplicateMatchWarning.DEATH_DATE_CONFLICT,
                DuplicateMatchWarning.SHARED_FAMILY_IS_NOT_IDENTITY);
    }

    @Test
    void aliasFamilyEvidenceWithContradictionsCanReachZeroButNeverNegative() {
        var source = new MemberDuplicateMatcher.Profile(
                "source name", Set.of("source name", "shared alias"), Gender.MALE,
                exact(LocalDate.of(1920, 1, 1)), exact(LocalDate.of(2000, 1, 1)),
                Set.of(), Set.of(5L));
        var candidate = new MemberDuplicateMatcher.Profile(
                "candidate name", Set.of("candidate name", "shared alias"), Gender.FEMALE,
                exact(LocalDate.of(1900, 1, 1)), exact(LocalDate.of(1980, 1, 1)),
                Set.of(), Set.of(5L));

        var match = matcher.match(source, candidate, true).orElseThrow();

        assertThat(match.signals()).containsExactly(
                DuplicateMatchSignal.ALIAS_NAME_MATCH, DuplicateMatchSignal.SHARED_PARTNER);
        assertThat(match.rankingScore()).isZero();
        assertThat(match.warnings()).contains(
                DuplicateMatchWarning.BIRTH_DATE_CONFLICT,
                DuplicateMatchWarning.DEATH_DATE_CONFLICT,
                DuplicateMatchWarning.GENDER_CONFLICT,
                DuplicateMatchWarning.SHARED_FAMILY_IS_NOT_IDENTITY,
                DuplicateMatchWarning.DIRECT_RELATIONSHIP_BETWEEN_PROFILES);
    }

    @ParameterizedTest
    @ValueSource(strings = {"SOURCE_NULL", "CANDIDATE_NULL", "SOURCE_UNKNOWN", "CANDIDATE_UNKNOWN", "SAME"})
    void missingUnknownOrEqualGenderNeverCreatesAConflict(String scenario) {
        Gender sourceGender = switch (scenario) {
            case "SOURCE_NULL" -> null;
            case "SOURCE_UNKNOWN" -> Gender.UNKNOWN;
            default -> Gender.MALE;
        };
        Gender candidateGender = switch (scenario) {
            case "CANDIDATE_NULL" -> null;
            case "CANDIDATE_UNKNOWN" -> Gender.UNKNOWN;
            default -> Gender.MALE;
        };
        var source = profile("test an", sourceGender, exact(LocalDate.of(1900, 1, 1)), null, Set.of(), Set.of());
        var candidate = profile("test an", candidateGender, exact(LocalDate.of(1900, 1, 1)), null, Set.of(), Set.of());

        var match = matcher.match(source, candidate, false).orElseThrow();

        assertThat(match.warnings()).doesNotContain(DuplicateMatchWarning.GENDER_CONFLICT);
        assertThat(match.signals()).contains(DuplicateMatchSignal.BIRTH_DATE_MATCH);
    }

    @Test
    void namesWithoutAnyIntersectionShortCircuitBeforeFamilyEvidence() {
        var source = profile("alpha", Gender.MALE, null, null, Set.of(), Set.of(7L));
        var candidate = profile("beta", Gender.MALE, null, null, Set.of(), Set.of(7L));

        assertThat(matcher.match(source, candidate, true)).isEmpty();
    }

    private MemberDuplicateMatcher.Profile profile(
            String primary, Gender gender, FamilyGraphSnapshot.Bounds birth,
            FamilyGraphSnapshot.Bounds death, Set<MemberDuplicateMatcher.Parent> parents, Set<Long> partners) {
        return new MemberDuplicateMatcher.Profile(primary, Set.of(primary), gender, birth, death, parents, partners);
    }

    private FamilyGraphSnapshot.Bounds exact(LocalDate date) {
        return bounds(GenealogyCalendar.SOLAR, DateQualifier.EXACT, date, date);
    }

    private FamilyGraphSnapshot.Bounds bounds(
            GenealogyCalendar calendar, DateQualifier qualifier, LocalDate earliest, LocalDate latest) {
        return new FamilyGraphSnapshot.Bounds(calendar, DatePrecision.DAY, qualifier, earliest, latest);
    }
}
