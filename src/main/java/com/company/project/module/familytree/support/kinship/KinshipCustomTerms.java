package com.company.project.module.familytree.support.kinship;

import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.KinshipPolicy;
import com.company.project.module.familytree.enums.KinshipTerm;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.model.FamilyGraphSnapshot;
import com.company.project.module.familytree.support.kinship.KinshipProofReader.DirectLineRoles;

/** Rewords only proven roles; unknown sex, branch or order retains the structural description. */
final class KinshipCustomTerms {
    private KinshipCustomTerms() {}

    static String word(FamilyGraphSnapshot graph, KinshipTerm term, String fallback) {
        return term == null || graph.policy() == KinshipPolicy.DESCRIPTIVE
                ? fallback : graph.termOverrides().getOrDefault(term, fallback);
    }

    static String ancestor(FamilyGraphSnapshot graph, int generations, DirectLineRoles roles, String fallback) {
        boolean male = roles.ancestorRole() == ParentRole.FATHER;
        boolean female = roles.ancestorRole() == ParentRole.MOTHER;
        if (!male && !female) return fallback;
        KinshipTerm term = switch (generations) {
            case 1 -> male ? KinshipTerm.FATHER : KinshipTerm.MOTHER;
            case 2 -> roles.branchRole() == ParentRole.FATHER
                    ? male ? KinshipTerm.PATERNAL_GRANDFATHER : KinshipTerm.PATERNAL_GRANDMOTHER
                    : roles.branchRole() == ParentRole.MOTHER
                            ? male ? KinshipTerm.MATERNAL_GRANDFATHER : KinshipTerm.MATERNAL_GRANDMOTHER : null;
            case 3 -> male ? KinshipTerm.GREAT_GRANDFATHER : KinshipTerm.GREAT_GRANDMOTHER;
            case 4 -> male ? KinshipTerm.GREAT_GREAT_GRANDFATHER : KinshipTerm.GREAT_GREAT_GRANDMOTHER;
            default -> null;
        };
        String custom = word(graph, term, null);
        if (custom == null) return fallback;
        String side = roles.branchRole() == ParentRole.FATHER ? " nội"
                : roles.branchRole() == ParentRole.MOTHER ? " ngoại" : "";
        return custom + (generations >= 3 ? side : "");
    }

    static String descendant(FamilyGraphSnapshot graph, int generations, Gender gender, String fallback) {
        KinshipTerm term = switch (generations) {
            case 1 -> gender == Gender.MALE ? KinshipTerm.SON
                    : gender == Gender.FEMALE ? KinshipTerm.DAUGHTER : KinshipTerm.CHILD;
            case 2 -> KinshipTerm.GRANDCHILD;
            case 3 -> KinshipTerm.GREAT_GRANDCHILD;
            case 4 -> KinshipTerm.GREAT_GREAT_GRANDCHILD;
            case 5 -> KinshipTerm.GREAT_GREAT_GREAT_GRANDCHILD;
            default -> null;
        };
        return word(graph, term, generations == 1 ? word(graph, KinshipTerm.CHILD, fallback) : fallback);
    }

    static KinshipTerm peerTerm(Gender gender, RelativeOrder order, String prefix) {
        if ((gender != Gender.MALE && gender != Gender.FEMALE)
                || (order != RelativeOrder.OLDER && order != RelativeOrder.YOUNGER)) return null;
        return KinshipTerm.valueOf(prefix + (order == RelativeOrder.OLDER ? "OLDER_" : "YOUNGER_")
                + (gender == Gender.MALE ? "BROTHER" : "SISTER"));
    }

    static String peer(FamilyGraphSnapshot graph, Gender gender, RelativeOrder order, boolean cousins) {
        String fallback = KinshipAddressFormatter.peerWord(gender, order) + (cousins ? " họ" : "");
        return word(graph, peerTerm(gender, order, cousins ? "COUSIN_" : ""), fallback);
    }

    static String parentInLaw(FamilyGraphSnapshot graph, Gender parent, Gender spouse, String fallback) {
        if ((parent != Gender.MALE && parent != Gender.FEMALE)
                || (spouse != Gender.MALE && spouse != Gender.FEMALE)) return fallback;
        return word(graph, KinshipTerm.valueOf((spouse == Gender.MALE ? "HUSBAND_" : "WIFE_")
                + (parent == Gender.MALE ? "FATHER" : "MOTHER")), fallback);
    }

    static String childInLaw(FamilyGraphSnapshot graph, Gender gender, boolean grandchild, String fallback) {
        KinshipTerm term = gender == Gender.MALE
                ? grandchild ? KinshipTerm.GRANDSON_IN_LAW : KinshipTerm.SON_IN_LAW
                : gender == Gender.FEMALE
                        ? grandchild ? KinshipTerm.GRANDDAUGHTER_IN_LAW : KinshipTerm.DAUGHTER_IN_LAW : null;
        return word(graph, term, fallback);
    }

    static String partner(FamilyGraphSnapshot graph, Gender gender, boolean unmarried, String fallback) {
        return word(graph, unmarried ? KinshipTerm.PARTNER : gender == Gender.MALE ? KinshipTerm.HUSBAND
                : gender == Gender.FEMALE ? KinshipTerm.WIFE : null, fallback);
    }
}
