package com.company.project.module.familytree.support.kinship;

import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.KinshipJuniorAddress;
import com.company.project.module.familytree.enums.KinshipPolicy;
import com.company.project.module.familytree.enums.KinshipTerm;
import com.company.project.module.familytree.enums.KinshipVocabulary;
import com.company.project.module.familytree.model.FamilyGraphSnapshot;

import java.util.Objects;

/** Starting vocabularies, chosen by the family; local terms can override each recorded role. */
final class KinshipVocabularyTerms {
    private KinshipVocabularyTerms() {}

    static String selectParentSiblingTitle(
            FamilyGraphSnapshot graph, ParentSiblingContext context) {
        if (!canSelectFamilyTitle(graph, context)) {
            return null;
        }
        KinshipTerm olderTerm = parentSiblingTerm(
                context.side(), context.parentSiblingGender(), RelativeOrder.OLDER);
        KinshipTerm youngerTerm = parentSiblingTerm(
                context.side(), context.parentSiblingGender(), RelativeOrder.YOUNGER);
        return selectByOrder(context.order(), termLabel(graph, olderTerm), termLabel(graph, youngerTerm));
    }

    static String selectParentSiblingSpouseTitle(
            FamilyGraphSnapshot graph, ParentSiblingContext context, Gender spouseGender) {
        if (!canSelectFamilyTitle(graph, context)) {
            return null;
        }
        KinshipTerm olderTerm = spouseTerm(
                parentSiblingTerm(
                        context.side(), context.parentSiblingGender(), RelativeOrder.OLDER));
        KinshipTerm youngerTerm = spouseTerm(
                parentSiblingTerm(
                        context.side(), context.parentSiblingGender(), RelativeOrder.YOUNGER));
        return selectByOrder(context.order(),
                spouseTitle(graph, olderTerm, context.parentSiblingGender(), spouseGender),
                spouseTitle(graph, youngerTerm, context.parentSiblingGender(), spouseGender));
    }

    private static boolean canSelectFamilyTitle(FamilyGraphSnapshot graph, ParentSiblingContext context) {
        boolean knownGender = context.parentSiblingGender() == Gender.MALE
                || context.parentSiblingGender() == Gender.FEMALE;
        boolean knownParentSide = "PATERNAL".equals(context.side()) || "MATERNAL".equals(context.side());
        return graph.policy() != KinshipPolicy.DESCRIPTIVE && knownGender && knownParentSide;
    }

    private static String spouseTitle(
            FamilyGraphSnapshot graph, KinshipTerm term, Gender siblingGender, Gender spouseGender) {
        String override = graph.termOverrides().get(term);
        if (override != null) {
            return override;
        }
        boolean conventionalGenders = (siblingGender == Gender.MALE && spouseGender == Gender.FEMALE)
                || (siblingGender == Gender.FEMALE && spouseGender == Gender.MALE);
        return conventionalGenders ? label(graph.vocabulary(), term) : null;
    }

    private static String selectByOrder(RelativeOrder order, String olderTitle, String youngerTitle) {
        return switch (order) {
            case OLDER -> olderTitle;
            case YOUNGER -> youngerTitle;
            case UNKNOWN -> Objects.equals(olderTitle, youngerTitle) ? olderTitle : null;
            case CONFLICT -> null;
        };
    }

    private static String termLabel(FamilyGraphSnapshot graph, KinshipTerm term) {
        String override = graph.termOverrides().get(term);
        if (override != null) {
            return override;
        }
        return label(graph.vocabulary(), term);
    }

    static String juniorAddress(FamilyGraphSnapshot graph) {
        if (graph.policy() != KinshipPolicy.DESCRIPTIVE
                && graph.juniorAddress() == KinshipJuniorAddress.CON) {
            return "con";
        }
        return "cháu";
    }

    static KinshipTerm parentSiblingTerm(String side, Gender gender, RelativeOrder order) {
        boolean older = order == RelativeOrder.OLDER;
        if ("PATERNAL".equals(side)) {
            if (gender == Gender.MALE) {
                return older ? KinshipTerm.PATERNAL_OLDER_BROTHER : KinshipTerm.PATERNAL_YOUNGER_BROTHER;
            }
            return older ? KinshipTerm.PATERNAL_OLDER_SISTER : KinshipTerm.PATERNAL_YOUNGER_SISTER;
        }
        if (gender == Gender.MALE) {
            return older ? KinshipTerm.MATERNAL_OLDER_BROTHER : KinshipTerm.MATERNAL_YOUNGER_BROTHER;
        }
        return older ? KinshipTerm.MATERNAL_OLDER_SISTER : KinshipTerm.MATERNAL_YOUNGER_SISTER;
    }

    static KinshipTerm spouseTerm(KinshipTerm term) {
        return switch (term) {
            case PATERNAL_OLDER_BROTHER, PATERNAL_OLDER_BROTHER_SPOUSE ->
                    KinshipTerm.PATERNAL_OLDER_BROTHER_SPOUSE;
            case PATERNAL_YOUNGER_BROTHER, PATERNAL_YOUNGER_BROTHER_SPOUSE ->
                    KinshipTerm.PATERNAL_YOUNGER_BROTHER_SPOUSE;
            case PATERNAL_OLDER_SISTER, PATERNAL_OLDER_SISTER_SPOUSE ->
                    KinshipTerm.PATERNAL_OLDER_SISTER_SPOUSE;
            case PATERNAL_YOUNGER_SISTER, PATERNAL_YOUNGER_SISTER_SPOUSE ->
                    KinshipTerm.PATERNAL_YOUNGER_SISTER_SPOUSE;
            case MATERNAL_OLDER_BROTHER, MATERNAL_OLDER_BROTHER_SPOUSE ->
                    KinshipTerm.MATERNAL_OLDER_BROTHER_SPOUSE;
            case MATERNAL_YOUNGER_BROTHER, MATERNAL_YOUNGER_BROTHER_SPOUSE ->
                    KinshipTerm.MATERNAL_YOUNGER_BROTHER_SPOUSE;
            case MATERNAL_OLDER_SISTER, MATERNAL_OLDER_SISTER_SPOUSE ->
                    KinshipTerm.MATERNAL_OLDER_SISTER_SPOUSE;
            case MATERNAL_YOUNGER_SISTER, MATERNAL_YOUNGER_SISTER_SPOUSE ->
                    KinshipTerm.MATERNAL_YOUNGER_SISTER_SPOUSE;
        };
    }

    static String label(KinshipVocabulary vocabulary, KinshipTerm term) {
        if (vocabulary == KinshipVocabulary.NORTHERN) {
            return switch (term) {
                case PATERNAL_OLDER_BROTHER,
                                PATERNAL_OLDER_SISTER,
                                MATERNAL_OLDER_BROTHER,
                                MATERNAL_OLDER_SISTER,
                                PATERNAL_OLDER_BROTHER_SPOUSE,
                                PATERNAL_OLDER_SISTER_SPOUSE,
                                MATERNAL_OLDER_BROTHER_SPOUSE,
                                MATERNAL_OLDER_SISTER_SPOUSE ->
                        "bác";
                case PATERNAL_YOUNGER_BROTHER,
                                PATERNAL_YOUNGER_SISTER_SPOUSE,
                                MATERNAL_YOUNGER_SISTER_SPOUSE ->
                        "chú";
                case PATERNAL_YOUNGER_SISTER -> "cô";
                case MATERNAL_YOUNGER_BROTHER -> "cậu";
                case MATERNAL_YOUNGER_SISTER -> "dì";
                case PATERNAL_YOUNGER_BROTHER_SPOUSE -> "thím";
                case MATERNAL_YOUNGER_BROTHER_SPOUSE -> "mợ";
            };
        }
        return switch (term) {
            case PATERNAL_OLDER_BROTHER, PATERNAL_OLDER_BROTHER_SPOUSE -> "bác";
            case PATERNAL_YOUNGER_BROTHER -> "chú";
            case PATERNAL_OLDER_SISTER, PATERNAL_YOUNGER_SISTER -> "cô";
            case MATERNAL_OLDER_BROTHER, MATERNAL_YOUNGER_BROTHER -> "cậu";
            case MATERNAL_OLDER_SISTER, MATERNAL_YOUNGER_SISTER -> "dì";
            case PATERNAL_YOUNGER_BROTHER_SPOUSE -> "thím";
            case MATERNAL_OLDER_BROTHER_SPOUSE, MATERNAL_YOUNGER_BROTHER_SPOUSE -> "mợ";
            // Hue and Quang Nam differ here. A CENTRAL family must choose its own label.
            case PATERNAL_OLDER_SISTER_SPOUSE,
                            PATERNAL_YOUNGER_SISTER_SPOUSE,
                            MATERNAL_OLDER_SISTER_SPOUSE,
                            MATERNAL_YOUNGER_SISTER_SPOUSE ->
                    vocabulary == KinshipVocabulary.SOUTHERN ? "dượng" : null;
        };
    }
}
