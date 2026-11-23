package com.company.project.module.familytree.support.kinship;

import static com.company.project.module.familytree.support.kinship.KinshipWords.childWord;
import static com.company.project.module.familytree.support.kinship.KinshipWords.parentWord;

import com.company.project.module.familytree.dto.response.KinshipResponse.Relation.RelationBuilder;
import com.company.project.module.familytree.dto.response.KinshipResponse.Relation;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.model.FamilyGraphSnapshot.Edge;
import com.company.project.module.familytree.support.kinship.ParentPathKinshipCalculator.AncestorPath;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Classifies a proven pair of parent paths and creates its structural description. */
final class ParentPathKinshipDescriber {
    Relation describe(AncestorPath fromPath, AncestorPath toPath, Map<Long, List<Edge>> parents) {
        String basis = Stream.concat(fromPath.edges().stream(), toPath.edges().stream())
                .map(Edge::kind).filter(Objects::nonNull).distinct()
                .map(Enum::name).sorted().collect(Collectors.joining("+"));
        RelationBuilder result = Relation.builder()
                .basis(basis).fromUp(fromPath.steps()).toUp(toPath.steps())
                .fromSide(side(fromPath)).toSide(side(toPath))
                .temporalState("NOT_APPLICABLE");
        if (fromPath.steps() == 0 || toPath.steps() == 0) {
            return describeDirectLine(fromPath, toPath, result);
        }
        if (fromPath.steps() == 1 && toPath.steps() == 1) {
            return describeSiblings(fromPath, toPath, parents, basis, result);
        }
        if (fromPath.steps() == 1 || toPath.steps() == 1) {
            return describeParentSibling(fromPath, toPath, result);
        }
        return describeCousins(fromPath, toPath, result);
    }

    private Relation describeDirectLine(
            AncestorPath fromPath, AncestorPath toPath, RelationBuilder result) {
        boolean fromIsAncestor = fromPath.steps() == 0;
        AncestorPath descendant = fromIsAncestor ? toPath : fromPath;
        String elder = ancestorLabel(descendant);
        String younger = descendantLabel(descendant);
        String type;
        if (descendant.steps() == 1) {
            type = fromIsAncestor ? "PARENT" : "CHILD";
        } else {
            type = fromIsAncestor ? "ANCESTOR" : "DESCENDANT";
        }
        return result.type(type)
                .fromCallsTo(fromIsAncestor ? younger : elder)
                .toCallsFrom(fromIsAncestor ? elder : younger).build();
    }

    private String descendantLabel(AncestorPath descendant) {
        return switch (descendant.steps()) {
            case 1 -> childWord(descendant.edges().get(0));
            case 2 -> "cháu";
            default -> "hậu duệ cách " + descendant.steps() + " thế hệ";
        };
    }

    private Relation describeSiblings(AncestorPath fromPath, AncestorPath toPath,
            Map<Long, List<Edge>> parents, String basis, RelationBuilder result) {
        String type = basis.equals("BIOLOGICAL")
                ? siblingType(fromPath.members().get(0), toPath.members().get(0), parents)
                : "FAMILY_SIBLINGS";
        String label = switch (type) {
            case "FULL_SIBLINGS" -> "người cùng cha mẹ (chưa rõ thứ bậc)";
            case "HALF_SIBLINGS" -> "người cùng một cha hoặc mẹ (chưa rõ thứ bậc)";
            case "FAMILY_SIBLINGS" -> "người cùng thế hệ trong gia đình (chưa rõ thứ bậc)";
            default -> "người cùng cha/mẹ được ghi nhận";
        };
        List<String> missingFacts = type.equals("SHARED_PARENT")
                ? List.of("OTHER_PARENT_NOT_AVAILABLE", "SIBLING_ORDER_UNAVAILABLE")
                : List.of("SIBLING_ORDER_UNAVAILABLE");
        return result.type(type).fromCallsTo(label).toCallsFrom(label)
                .missingFacts(missingFacts).build();
    }

    private Relation describeParentSibling(
            AncestorPath fromPath, AncestorPath toPath, RelationBuilder result) {
        boolean fromIsElder = fromPath.steps() == 1;
        AncestorPath descendant = fromIsElder ? toPath : fromPath;
        int removed = Math.abs(fromPath.steps() - toPath.steps());
        String elder = descendant.steps() == 2
                ? "người cùng thế hệ (chưa rõ thứ bậc) của " + parentWord(descendant.edges().get(0))
                : "người cùng thế hệ (chưa rõ thứ bậc) của tổ tiên cách " + (descendant.steps() - 1) + " thế hệ";
        String younger = descendant.steps() == 2
                ? "cháu" : "hậu duệ thuộc hàng cháu, lệch " + removed + " thế hệ";
        return result.type(fromIsElder ? "UNCLE_AUNT" : "NEPHEW_NIECE")
                .fromCallsTo(fromIsElder ? younger : elder)
                .toCallsFrom(fromIsElder ? elder : younger)
                .removed(removed).missingFacts(List.of("PARENT_SIBLING_ORDER_UNAVAILABLE")).build();
    }

    private Relation describeCousins(
            AncestorPath fromPath, AncestorPath toPath, RelationBuilder result) {
        int removed = Math.abs(fromPath.steps() - toPath.steps());
        String label = removed == 0 ? "họ hàng cùng thế hệ (chưa rõ thứ bậc)" : "họ hàng lệch " + removed + " thế hệ";
        return result.type("COUSINS").fromCallsTo(label).toCallsFrom(label)
                .cousinDegree(Math.min(fromPath.steps(), toPath.steps()) - 1).removed(removed)
                .missingFacts(List.of("COUSIN_ORDER_POLICY_REQUIRED")).build();
    }

    private String siblingType(Long fromMemberId, Long toMemberId, Map<Long, List<Edge>> parents) {
        Map<ParentRole, Long> fromParents = knownBiologicalParents(fromMemberId, parents),
                toParents = knownBiologicalParents(toMemberId, parents);
        if (fromParents.size() == 2 && toParents.size() == 2) {
            if (fromParents.equals(toParents)) {
                return "FULL_SIBLINGS";
            }
            if (Objects.equals(fromParents.get(ParentRole.FATHER), toParents.get(ParentRole.FATHER))
                    ^ Objects.equals(fromParents.get(ParentRole.MOTHER), toParents.get(ParentRole.MOTHER))) {
                return "HALF_SIBLINGS";
            }
        }
        return "SHARED_PARENT";
    }

    private Map<ParentRole, Long> knownBiologicalParents(
            Long child, Map<Long, List<Edge>> parents) {
        Map<ParentRole, Long> roles = new EnumMap<>(ParentRole.class);
        var sources =
                parents.getOrDefault(child, List.of()).stream()
                        .filter(e -> e.kind() == ParentageKind.BIOLOGICAL)
                        .toList();
        if (sources.size() != 2) {
            return roles;
        }
        for (var edge : sources) {
            if (edge.role() == ParentRole.FATHER || edge.role() == ParentRole.MOTHER) {
                roles.put(edge.role(), edge.fromMemberId());
            }
        }
        return roles;
    }

    private String ancestorLabel(AncestorPath descendant) {
        int n = descendant.steps();
        var last = descendant.edges().get(n - 1);
        if (n == 1) {
            return parentWord(last);
        }
        if (n == 2) {
            String role =
                    last.role() == ParentRole.FATHER
                            ? "ông"
                            : last.role() == ParentRole.MOTHER ? "bà" : "ông/bà";
            String side = side(descendant);
            return role
                    + (side.equals("PATERNAL") ? " nội" : side.equals("MATERNAL") ? " ngoại" : "");
        }
        return "tổ tiên cách " + n + " thế hệ";
    }

    private String side(AncestorPath p) {
        return p.steps() == 0
                ? "NONE"
                : p.edges().get(0).role() == ParentRole.FATHER
                        ? "PATERNAL"
                        : p.edges().get(0).role() == ParentRole.MOTHER ? "MATERNAL" : "UNSPECIFIED";
    }

}
