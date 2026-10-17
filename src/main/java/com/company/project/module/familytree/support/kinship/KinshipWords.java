package com.company.project.module.familytree.support.kinship;

import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.model.FamilyGraphSnapshot.Edge;

/** Descriptive parent/child words shared by structural and affinal paths. */
final class KinshipWords {
    private KinshipWords() {}

    static String parentWord(Edge edge) {
        return (edge.role() == ParentRole.FATHER
                        ? "cha"
                        : edge.role() == ParentRole.MOTHER ? "mẹ" : "cha/mẹ")
                + (edge.kind() == ParentageKind.ADOPTIVE
                        ? " nuôi"
                        : edge.kind() == ParentageKind.LEGAL ? " pháp lý (được ghi nhận)" : "");
    }

    static String childWord(Edge edge) {
        return "con"
                + (edge.kind() == ParentageKind.ADOPTIVE
                        ? " nuôi"
                        : edge.kind() == ParentageKind.LEGAL
                                ? " theo quan hệ pháp lý được ghi nhận"
                                : "");
    }

}
