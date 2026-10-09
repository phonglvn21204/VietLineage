package com.company.project.module.familytree.support;

import com.company.project.module.familytree.enums.KinshipTerm;
import com.company.project.module.familytree.enums.KinshipVocabulary;

/** Starting vocabularies, chosen by the family; local terms can override each recorded role. */
final class KinshipVocabularyTerms {
    private KinshipVocabularyTerms() {}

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
