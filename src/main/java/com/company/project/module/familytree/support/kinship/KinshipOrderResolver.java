package com.company.project.module.familytree.support.kinship;

import com.company.project.module.familytree.model.FamilyGraphSnapshot;

import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Resolves recorded sibling order within one parent group and non-overlapping birth ranges. */
@Component
public class KinshipOrderResolver {
    public RelativeOrder resolve(
            FamilyGraphSnapshot graph, Long parentId, Long firstMemberId, Long secondMemberId) {
        RelativeOrder asserted =
                resolveFromAssertions(graph, parentId, firstMemberId, secondMemberId);
        RelativeOrder birthOrder = resolveFromBirthRange(graph, firstMemberId, secondMemberId);
        return combine(List.of(asserted, birthOrder));
    }

    public RelativeOrder resolveFromBirthRange(
            FamilyGraphSnapshot graph, Long firstMemberId, Long secondMemberId) {
        var first = graph.nodes().get(firstMemberId);
        var second = graph.nodes().get(secondMemberId);
        if (first == null || second == null) {
            return RelativeOrder.UNKNOWN;
        }
        if (first.latestBirth() != null
                && second.earliestBirth() != null
                && first.latestBirth().isBefore(second.earliestBirth())) {
            return RelativeOrder.OLDER;
        }
        if (second.latestBirth() != null
                && first.earliestBirth() != null
                && second.latestBirth().isBefore(first.earliestBirth())) {
            return RelativeOrder.YOUNGER;
        }
        return RelativeOrder.UNKNOWN;
    }

    public RelativeOrder combine(List<RelativeOrder> proofs) {
        boolean hasOlder = proofs.contains(RelativeOrder.OLDER);
        boolean hasYounger = proofs.contains(RelativeOrder.YOUNGER);
        if (proofs.contains(RelativeOrder.CONFLICT) || hasOlder && hasYounger) {
            return RelativeOrder.CONFLICT;
        }
        if (hasOlder) {
            return RelativeOrder.OLDER;
        }
        if (hasYounger) {
            return RelativeOrder.YOUNGER;
        }
        return RelativeOrder.UNKNOWN;
    }

    private RelativeOrder resolveFromAssertions(
            FamilyGraphSnapshot graph, Long parentId, Long firstMemberId, Long secondMemberId) {
        Map<Long, List<Long>> olderToYounger = new HashMap<>();
        Set<Long> children = new HashSet<>();
        for (var edge : graph.edges()) {
            if (edge.isParent() && edge.fromMemberId().equals(parentId)) {
                children.add(edge.toMemberId());
            }
        }
        for (var assertion : graph.siblingOrders()) {
            if (assertion.parentId().equals(parentId)
                    && children.contains(assertion.olderMemberId())
                    && children.contains(assertion.youngerMemberId())) {
                olderToYounger
                        .computeIfAbsent(assertion.olderMemberId(), key -> new ArrayList<>())
                        .add(assertion.youngerMemberId());
            }
        }
        boolean firstIsOlder = reachable(firstMemberId, secondMemberId, olderToYounger);
        boolean secondIsOlder = reachable(secondMemberId, firstMemberId, olderToYounger);
        if (firstIsOlder && secondIsOlder) {
            return RelativeOrder.CONFLICT;
        }
        if (firstIsOlder) {
            return RelativeOrder.OLDER;
        }
        if (secondIsOlder) {
            return RelativeOrder.YOUNGER;
        }
        return RelativeOrder.UNKNOWN;
    }

    private boolean reachable(Long from, Long to, Map<Long, List<Long>> olderToYounger) {
        var queue = new ArrayDeque<Long>();
        var seen = new HashSet<Long>();
        queue.add(from);
        while (!queue.isEmpty()) {
            Long memberId = queue.remove();
            if (memberId.equals(to)) {
                return true;
            }
            if (seen.add(memberId)) {
                queue.addAll(olderToYounger.getOrDefault(memberId, List.of()));
            }
        }
        return false;
    }
}
