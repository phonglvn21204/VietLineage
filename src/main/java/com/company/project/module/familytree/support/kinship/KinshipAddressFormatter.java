package com.company.project.module.familytree.support.kinship;

import com.company.project.module.familytree.dto.response.KinshipResponse.Relation;
import com.company.project.module.familytree.enums.Gender;

import java.util.ArrayList;
import java.util.LinkedHashSet;

/** Formats addresses and descriptions without changing structural relations or proof paths. */
final class KinshipAddressFormatter {
    private KinshipAddressFormatter() {}

    static Relation withDescriptions(Relation relation) {
        return relation.toBuilder()
                .fromToDescription(
                        relation.fromToDescription() == null
                                ? relation.fromCallsTo()
                                : relation.fromToDescription())
                .toFromDescription(
                        relation.toFromDescription() == null
                                ? relation.toCallsFrom()
                                : relation.toFromDescription())
                .build();
    }

    static String peerQualifier(Relation relation) {
        return switch (relation.type()) {
            case "COUSINS" -> " họ";
            case "HALF_SIBLINGS" -> " cùng một cha hoặc mẹ";
            case "SHARED_PARENT" -> " cùng cha/mẹ được ghi nhận";
            default -> "";
        };
    }

    static String peerWord(Gender gender, RelativeOrder order) {
        if (order == RelativeOrder.UNKNOWN) {
            return gender == Gender.MALE ? "người nam cùng thế hệ (chưa rõ thứ bậc)"
                    : gender == Gender.FEMALE ? "người nữ cùng thế hệ (chưa rõ thứ bậc)" : "người cùng thế hệ (chưa rõ thứ bậc)";
        }
        if (order == RelativeOrder.YOUNGER) {
            return "em";
        }
        if (gender == Gender.MALE) {
            return "anh";
        }
        return gender == Gender.FEMALE ? "chị" : "người lớn hơn (chưa rõ giới tính)";
    }

    static String parentSiblingDescription(ParentSiblingContext context) {
        String parent =
                "PATERNAL".equals(context.side())
                        ? "cha"
                        : "MATERNAL".equals(context.side()) ? "mẹ" : "cha/mẹ";
        String sibling = peerWord(context.parentSiblingGender(), context.order());
        return sibling + " của " + parent;
    }

    static String familySuffix(String basis, String temporalState) {
        String qualifier = "";
        if (basis != null && (basis.contains("ADOPTIVE") || basis.contains("LEGAL"))) {
            String kind = "pháp lý";
            if (basis.contains("ADOPTIVE")) {
                kind = basis.contains("LEGAL") ? "nuôi/pháp lý" : "nuôi";
            }
            qualifier = " (tuyến gia đình được ghi nhận: " + kind + ")";
        }
        return qualifier + ("HISTORICAL".equals(temporalState) ? " (quan hệ lịch sử)" : "");
    }

    /** Labels are assembled subject -> senior; reverse queries swap only the four label fields. */
    static Relation inQueryDirection(Relation result, Long from, Long subjectId) {
        if (from.equals(subjectId)) {
            return result;
        }
        return result.toBuilder()
                .fromCallsTo(result.toCallsFrom())
                .toCallsFrom(result.fromCallsTo())
                .fromToDescription(result.toFromDescription())
                .toFromDescription(result.fromToDescription())
                .build();
    }

    static Relation addMissing(Relation relation, String fact) {
        var missing = new LinkedHashSet<>(relation.missingFacts());
        missing.add(fact);
        return relation.toBuilder().missingFacts(new ArrayList<>(missing)).build();
    }
}
