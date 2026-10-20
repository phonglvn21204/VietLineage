package com.company.project.module.familytree.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.enums.DuplicateMatchWarning;
import org.junit.jupiter.api.Test;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

class DuplicateReviewCorpusTest {
    private record Sample(MemberDuplicateMatcher.Profile a, MemberDuplicateMatcher.Profile b, boolean duplicate) {}

    @Test
    void smallLabeledCorpusDocumentsFalsePositivesAndNegativesInsteadOfClaimingIdentity() {
        var one = profile("Synthetic Alpha", 1980, Set.of());
        var samples = List.of(
                new Sample(one, profile("Synthetic Alpha", 1980, Set.of()), true),
                new Sample(one, profile("synthetic alpha", 1980, Set.of()), true),
                new Sample(profile("Original synthetic", 1980, Set.of("shared alias")),
                        profile("Other synthetic", 1980, Set.of("shared alias")), true),
                new Sample(one, profile("Synthetic Alpha", 1980, Set.of()), false),
                new Sample(one, profile("Different synthetic", 1980, Set.of()), true),
                new Sample(profile("Synthetic Alpha", null, Set.of()), profile("Synthetic Alpha", null, Set.of()), false),
                new Sample(one, profile("Different synthetic", 1980, Set.of()), false),
                new Sample(one, profile("Synthetic Alpha", 1990, Set.of()), false));
        var matcher = new MemberDuplicateMatcher();
        int tp = 0, fp = 0, fn = 0, tn = 0;
        for (var sample : samples) {
            var match = matcher.match(sample.a(), sample.b(), false);
            match.ifPresent(m -> assertThat(m.warnings()).contains(DuplicateMatchWarning.MANUAL_REVIEW_REQUIRED));
            if (match.isPresent() && sample.duplicate()) {
                tp++;
            } else if (match.isPresent()) {
                fp++;
            } else if (sample.duplicate()) {
                fn++;
            } else {
                tn++;
            }
        }
        assertThat(List.of(tp, fp, fn, tn)).containsExactly(3, 1, 1, 3);
        System.out.println("DUP_REVIEW_SYNTHETIC_CORPUS=8; TP=3; FP=1; FN=1; TN=3; NOT_CALIBRATED");
    }

    private MemberDuplicateMatcher.Profile profile(String name, Integer year, Set<String> aliases) {
        var member = FamilyMember.builder().fullName(name)
                .dateOfBirth(year == null ? null : LocalDate.of(year, 5, 12)).build();
        return MemberDuplicateMatcher.Profile.from(member, aliases, Set.of(), Set.of());
    }
}

