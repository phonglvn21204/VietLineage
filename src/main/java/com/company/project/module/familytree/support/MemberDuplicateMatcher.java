package com.company.project.module.familytree.support;

import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.GenealogyDate;
import com.company.project.module.familytree.enums.DateQualifier;
import com.company.project.module.familytree.enums.DuplicateMatchSignal;
import com.company.project.module.familytree.enums.DuplicateMatchWarning;
import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.GenealogyCalendar;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.model.FamilyGraphSnapshot;

import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Conservative exact-name blocking with corroboration; never an automatic identity decision. */
@Component
public class MemberDuplicateMatcher {
    public record Parent(Long memberId, ParentageKind kind, ParentRole role) {}

    public record Profile(
            String primaryName,
            Set<String> names,
            Gender gender,
            FamilyGraphSnapshot.Bounds birth,
            FamilyGraphSnapshot.Bounds death,
            Set<Parent> parents,
            Set<Long> partners) {
        public static Profile from(
                FamilyMember member, Set<String> aliases, Set<Parent> parents, Set<Long> partners) {
            var primary = VietnameseNameNormalizer.search(member.getFullName());
            var names = new HashSet<>(aliases);
            names.add(primary);
            names.remove("");
            return new Profile(
                    primary,
                    Set.copyOf(names),
                    member.getGender(),
                    FamilyGraphSnapshot.Bounds.from(
                            member.getBirthDate() == null
                                    ? GenealogyDate.exact(member.getDateOfBirth())
                                    : member.getBirthDate()),
                    FamilyGraphSnapshot.Bounds.from(
                            member.getDeathDate() == null
                                    ? GenealogyDate.exact(member.getDateOfDeath())
                                    : member.getDeathDate()),
                    Set.copyOf(parents),
                    Set.copyOf(partners));
        }
    }

    public record Match(
            int rankingScore,
            List<DuplicateMatchSignal> signals,
            List<DuplicateMatchWarning> warnings) {}

    public Optional<Match> match(Profile source, Profile candidate, boolean directlyRelated) {
        if (source.names().stream().noneMatch(candidate.names()::contains)) {
            return Optional.empty();
        }
        var signals = new ArrayList<DuplicateMatchSignal>();
        var warnings = new ArrayList<DuplicateMatchWarning>();
        boolean primary =
                !source.primaryName().isEmpty()
                        && source.primaryName().equals(candidate.primaryName());
        signals.add(
                primary
                        ? DuplicateMatchSignal.NORMALIZED_FULL_NAME_MATCH
                        : DuplicateMatchSignal.ALIAS_NAME_MATCH);
        int score = primary ? 40 : 30;
        if (sameDay(source.birth(), candidate.birth())) {
            signals.add(DuplicateMatchSignal.BIRTH_DATE_MATCH);
            score += 40;
        } else if (sameYear(source.birth(), candidate.birth())
                && !disjoint(source.birth(), candidate.birth())) {
            signals.add(DuplicateMatchSignal.BIRTH_YEAR_MATCH);
            warnings.add(DuplicateMatchWarning.PARTIAL_BIRTH_DATE_ONLY);
            score += 15;
        }
        if (sameDay(source.death(), candidate.death())) {
            signals.add(DuplicateMatchSignal.DEATH_DATE_MATCH);
            score += 30;
        }
        if (source.parents().stream().anyMatch(candidate.parents()::contains)) {
            signals.add(DuplicateMatchSignal.SHARED_PARENT);
            score += 25;
        }
        if (source.partners().stream().anyMatch(candidate.partners()::contains)) {
            signals.add(DuplicateMatchSignal.SHARED_PARTNER);
            score += 20;
        }
        if (signals.size() == 1) {
            return Optional.empty();
        }
        warnings.add(DuplicateMatchWarning.MANUAL_REVIEW_REQUIRED);
        if (disjoint(source.birth(), candidate.birth())) {
            warnings.add(DuplicateMatchWarning.BIRTH_DATE_CONFLICT);
            score -= 20;
        }
        if (disjoint(source.death(), candidate.death())) {
            warnings.add(DuplicateMatchWarning.DEATH_DATE_CONFLICT);
            score -= 20;
        }
        if (source.gender() != null && candidate.gender() != null
                && source.gender() != Gender.UNKNOWN && candidate.gender() != Gender.UNKNOWN
                && source.gender() != candidate.gender()) {
            warnings.add(DuplicateMatchWarning.GENDER_CONFLICT);
            score -= 10;
        }
        if (signals.contains(DuplicateMatchSignal.SHARED_PARENT)
                || signals.contains(DuplicateMatchSignal.SHARED_PARTNER)) {
            warnings.add(DuplicateMatchWarning.SHARED_FAMILY_IS_NOT_IDENTITY);
        }
        if (directlyRelated) {
            warnings.add(DuplicateMatchWarning.DIRECT_RELATIONSHIP_BETWEEN_PROFILES);
        }
        return Optional.of(new Match(
                Math.max(0, Math.min(100, score)), List.copyOf(signals), List.copyOf(warnings)));
    }

    private boolean sameDay(FamilyGraphSnapshot.Bounds a, FamilyGraphSnapshot.Bounds b) {
        return exactDay(a) != null && exactDay(a).equals(exactDay(b));
    }

    private LocalDate exactDay(FamilyGraphSnapshot.Bounds date) {
        return date != null && date.calendar() == GenealogyCalendar.SOLAR
                        && date.qualifier() == DateQualifier.EXACT
                        && date.earliest() != null && date.earliest().equals(date.latest())
                ? date.earliest() : null;
    }

    private boolean sameYear(FamilyGraphSnapshot.Bounds a, FamilyGraphSnapshot.Bounds b) {
        return recordedYear(a) != null && recordedYear(a).equals(recordedYear(b));
    }

    private Integer recordedYear(FamilyGraphSnapshot.Bounds date) {
        return date != null && date.calendar() == GenealogyCalendar.SOLAR
                        && date.qualifier() == DateQualifier.EXACT
                        && date.earliest() != null && date.latest() != null
                        && date.earliest().getYear() == date.latest().getYear()
                ? date.earliest().getYear() : null;
    }

    private boolean disjoint(FamilyGraphSnapshot.Bounds a, FamilyGraphSnapshot.Bounds b) {
        return a != null && b != null
                && (a.latest() != null && b.earliest() != null && a.latest().isBefore(b.earliest())
                        || b.latest() != null && a.earliest() != null
                                && b.latest().isBefore(a.earliest()));
    }
}
