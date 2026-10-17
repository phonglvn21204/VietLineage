package com.company.project.module.familytree.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.GenealogyDate;
import com.company.project.module.familytree.enums.DatePrecision;
import com.company.project.module.familytree.enums.DateQualifier;
import com.company.project.module.familytree.enums.DuplicateMatchSignal;
import com.company.project.module.familytree.enums.DuplicateMatchWarning;
import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.GenealogyCalendar;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.text.Normalizer;
import java.time.LocalDate;
import java.util.Set;

class MemberDuplicateMatcherTest {
    private final MemberDuplicateMatcher matcher = new MemberDuplicateMatcher();

    @Test
    void namesAloneAreNotEnoughEvenWithTheSameGender() {
        assertThat(matcher.match(profile(member("Test An")), profile(member("Test An")), false))
                .isEmpty();
    }

    @Test
    void sameSurnameAndBirthdayAreNotEnough() {
        assertThat(matcher.match(profile(born("Test An")), profile(born("Test Binh")), false))
                .isEmpty();
    }

    @Test
    void accentsDUnicodeAndSpacesNormalizeWithoutChangingTheOriginal() {
        var first = born("\u0110\u1ed7  Th\u1ecb \u00c1nh");
        var second = born("do thi anh");
        first.setFullName(Normalizer.normalize(first.getFullName(), Normalizer.Form.NFD));
        var result = matcher.match(profile(first), profile(second), false).orElseThrow();
        assertThat(result.signals()).containsExactly(DuplicateMatchSignal.NORMALIZED_FULL_NAME_MATCH,
                DuplicateMatchSignal.BIRTH_DATE_MATCH);
        assertThat(result.rankingScore()).isEqualTo(80);
        assertThat(first.getFullName()).startsWith("\u0110");
    }

    @Test
    void aliasMatchRequiresAnIndependentFact() {
        var first = born("Test An");
        var second = born("Test Binh");
        var alias = MemberDuplicateMatcher.Profile.from(second, Set.of("test an"), Set.of(), Set.of());
        assertThat(matcher.match(profile(first), alias, false).orElseThrow().signals())
                .contains(DuplicateMatchSignal.ALIAS_NAME_MATCH);
        second.setDateOfBirth(null);
        assertThat(matcher.match(profile(first), MemberDuplicateMatcher.Profile.from(second,
                Set.of("test an"), Set.of(), Set.of()), false)).isEmpty();
    }

    @Test
    void exactYearIsWeakEvidenceAndNotAnExactBirthday() {
        var first = born("Test An");
        first.setBirthDate(year(DateQualifier.EXACT));
        var result = matcher.match(profile(first), profile(born("Test An")), false).orElseThrow();
        assertThat(result.signals()).contains(DuplicateMatchSignal.BIRTH_YEAR_MATCH)
                .doesNotContain(DuplicateMatchSignal.BIRTH_DATE_MATCH);
        assertThat(result.warnings()).contains(DuplicateMatchWarning.PARTIAL_BIRTH_DATE_ONLY);
        assertThat(result.rankingScore()).isEqualTo(55);
    }

    @ParameterizedTest
    @EnumSource(value = DateQualifier.class, names = {"APPROXIMATE", "UNKNOWN", "BEFORE", "AFTER"})
    void uncertainYearsAreNotPositiveBirthMatches(DateQualifier qualifier) {
        var first = born("Test An");
        first.setBirthDate(year(qualifier));
        assertThat(matcher.match(profile(first), profile(born("Test An")), false)).isEmpty();
    }

    @Test
    void rangeOverlapIsNotAnExactMatch() {
        var first = born("Test An");
        first.setBirthDate(GenealogyDate.builder().calendar(GenealogyCalendar.SOLAR)
                .precision(DatePrecision.UNKNOWN).qualifier(DateQualifier.RANGE)
                .rangeStart(LocalDate.of(1900, 1, 1)).rangeEnd(LocalDate.of(1901, 1, 1)).build());
        assertThat(matcher.match(profile(first), profile(born("Test An")), false)).isEmpty();
    }

    @Test
    void lunarDateDoesNotEqualSolarDateOrFallBackToLegacyDate() {
        var first = born("Test An");
        var lunar = GenealogyDate.exact(first.getDateOfBirth());
        lunar.setCalendar(GenealogyCalendar.LUNAR);
        first.setBirthDate(lunar);
        assertThat(matcher.match(profile(first), profile(born("Test An")), false)).isEmpty();
    }

    @Test
    void malformedLegacyDateDoesNotBecomeSupportingEvidence() {
        var first = born("Test An");
        first.setBirthDate(GenealogyDate.builder().year(1900).build());
        assertThat(matcher.match(profile(first), profile(born("Test An")), false)).isEmpty();
    }

    @Test
    void differentExactBirthdaysDoNotBecomeAYearMatch() {
        var first = born("Test An");
        first.setDateOfBirth(LocalDate.of(1900, 7, 2));
        assertThat(matcher.match(profile(first), profile(born("Test An")), false)).isEmpty();
    }

    @Test
    void sameExactDeathDateCanSupportAnOtherwiseUnknownBirth() {
        var first = member("Test An");
        var second = member("Test An");
        first.setDateOfDeath(LocalDate.of(1980, 7, 1));
        second.setDateOfDeath(first.getDateOfDeath());
        assertThat(matcher.match(profile(first), profile(second), false).orElseThrow().signals())
                .containsExactly(DuplicateMatchSignal.NORMALIZED_FULL_NAME_MATCH,
                        DuplicateMatchSignal.DEATH_DATE_MATCH);
    }

    @Test
    void parentageKindAndRoleMustMatchAndSharedFamilyIsNeverIdentityProof() {
        var first = member("Test An");
        var parent = new MemberDuplicateMatcher.Parent(99L, ParentageKind.BIOLOGICAL, ParentRole.FATHER);
        var source = MemberDuplicateMatcher.Profile.from(first, Set.of(), Set.of(parent), Set.of());
        var candidate = MemberDuplicateMatcher.Profile.from(first, Set.of(), Set.of(parent), Set.of());
        assertThat(matcher.match(source, candidate, false).orElseThrow().warnings())
                .contains(DuplicateMatchWarning.SHARED_FAMILY_IS_NOT_IDENTITY);
        var adopted = new MemberDuplicateMatcher.Parent(99L, ParentageKind.ADOPTIVE, ParentRole.FATHER);
        assertThat(matcher.match(source, MemberDuplicateMatcher.Profile.from(first,
                Set.of(), Set.of(adopted), Set.of()), false)).isEmpty();
    }

    @Test
    void commonPartnerSupportsReviewWithoutInferringABloodRelationship() {
        var first = MemberDuplicateMatcher.Profile.from(member("Test An"), Set.of(), Set.of(), Set.of(99L));
        var match = matcher.match(first, first, false).orElseThrow();
        assertThat(match.signals()).contains(DuplicateMatchSignal.SHARED_PARTNER)
                .doesNotContain(DuplicateMatchSignal.SHARED_PARENT);
    }

    @Test
    void contradictionsAreExplainedAndLowerPriorityNotSilentlyDropped() {
        var first = born("Test An");
        var second = born("Test An");
        first.setGender(Gender.MALE);
        second.setGender(Gender.FEMALE);
        first.setDateOfDeath(LocalDate.of(1980, 1, 1));
        second.setDateOfDeath(LocalDate.of(1981, 1, 1));
        var match = matcher.match(profile(first), profile(second), true).orElseThrow();
        assertThat(match.rankingScore()).isEqualTo(50);
        assertThat(match.warnings()).contains(DuplicateMatchWarning.DEATH_DATE_CONFLICT,
                DuplicateMatchWarning.GENDER_CONFLICT,
                DuplicateMatchWarning.DIRECT_RELATIONSHIP_BETWEEN_PROFILES,
                DuplicateMatchWarning.MANUAL_REVIEW_REQUIRED);
    }

    @Test
    void conflictingBirthWithOtherEvidenceHasAnExplicitWarning() {
        var first = born("Test An");
        var second = born("Test An");
        second.setDateOfBirth(LocalDate.of(1901, 7, 1));
        first.setDateOfDeath(LocalDate.of(1980, 7, 1));
        second.setDateOfDeath(first.getDateOfDeath());
        assertThat(matcher.match(profile(first), profile(second), false).orElseThrow().warnings())
                .contains(DuplicateMatchWarning.BIRTH_DATE_CONFLICT);
    }

    @Test
    void missingAndUnknownGenderAreNotConflicts() {
        var first = born("Test An");
        var second = born("Test An");
        second.setGender(Gender.UNKNOWN);
        assertThat(matcher.match(profile(first), profile(second), false).orElseThrow().warnings())
                .doesNotContain(DuplicateMatchWarning.GENDER_CONFLICT);
    }

    @Test
    void combinedEvidenceIsCappedAndNeverClaimsAutomaticIdentity() {
        var first = born("Test An");
        first.setDateOfDeath(LocalDate.of(1980, 7, 1));
        var parent = new MemberDuplicateMatcher.Parent(99L, ParentageKind.BIOLOGICAL, ParentRole.FATHER);
        var profile = MemberDuplicateMatcher.Profile.from(first, Set.of(), Set.of(parent), Set.of(100L));
        var result = matcher.match(profile, profile, false).orElseThrow();
        assertThat(result.rankingScore()).isEqualTo(100);
        assertThat(result.warnings()).contains(DuplicateMatchWarning.MANUAL_REVIEW_REQUIRED,
                DuplicateMatchWarning.SHARED_FAMILY_IS_NOT_IDENTITY);
    }

    @Test
    void emptyNamesNeverCreateACandidate() {
        assertThat(matcher.match(profile(born("")), profile(born("")), false)).isEmpty();
    }

    private FamilyMember member(String name) {
        return FamilyMember.builder().fullName(name).build();
    }

    private FamilyMember born(String name) {
        var member = member(name);
        member.setDateOfBirth(LocalDate.of(1900, 7, 1));
        return member;
    }

    private MemberDuplicateMatcher.Profile profile(FamilyMember member) {
        return MemberDuplicateMatcher.Profile.from(member, Set.of(), Set.of(), Set.of());
    }

    private GenealogyDate year(DateQualifier qualifier) {
        return GenealogyDate.builder().calendar(GenealogyCalendar.SOLAR).precision(DatePrecision.YEAR)
                .qualifier(qualifier).year(1900).build();
    }
}
