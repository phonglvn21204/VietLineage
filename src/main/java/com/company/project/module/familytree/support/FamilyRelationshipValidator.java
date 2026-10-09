package com.company.project.module.familytree.support;

import com.company.project.common.exception.BadRequestException;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.GenealogyDate;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.exception.GenealogyException;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** All writers, including proposals and merges, validate against the tree locked by the caller. */
@Component
@RequiredArgsConstructor
public class FamilyRelationshipValidator {
    private final FamilyRelationshipRepository relationships;

    public static boolean ancestry(FamilyRelationship e) {
        return e.getRelationshipType() == RelationshipType.PARENT_CHILD
                || e.getRelationshipType() == RelationshipType.ANCESTOR_ASSERTION;
    }

    public static boolean partnership(RelationshipType type) {
        return type == RelationshipType.SPOUSE || type == RelationshipType.PARTNER;
    }

    public void validate(FamilyRelationship edge) {
        facts(edge, false);
        if (edge.getStatus() != RelationshipStatus.ACCEPTED) {
            edge.setCanonicalKey(null);
            return;
        }
        List<FamilyRelationship> existing =
                relationships
                        .findByFamilyTreeIdAndStatus(
                                edge.getFamilyTree().getId(), RelationshipStatus.ACCEPTED)
                        .stream()
                        .filter(e -> !Objects.equals(e.getId(), edge.getId()))
                        .toList();
        var finalEdges = new ArrayList<>(existing);
        finalEdges.add(edge);
        validateAll(finalEdges);
    }

    private void facts(FamilyRelationship edge, boolean historical) {
        if (edge.getFromMember().getId().equals(edge.getToMember().getId())) {
            throw new BadRequestException("Self relationships are invalid");
        }
        Long treeId = edge.getFamilyTree().getId();
        for (FamilyMember m : List.of(edge.getFromMember(), edge.getToMember())) {
            if (!treeId.equals(m.getFamilyTree().getId())) {
                throw new BadRequestException("Relationship endpoints must belong to the tree");
            }
            if (!historical && (m.isArchived() || m.getMergedInto() != null)) {
                conflict("MEMBER_ARCHIVED", "Relationship endpoint is archived");
            }
        }
        if (edge.getRelationshipType() == RelationshipType.PARENT_CHILD) {
            if (edge.getParentageKind() == null || edge.getParentRole() == null) {
                throw new BadRequestException("Parentage kind and role are required");
            }
            if (edge.getStatus() == RelationshipStatus.ACCEPTED) {
                chronology(edge.getFromMember(), edge.getToMember(), edge.getParentageKind());
            }
        } else if (edge.getParentRole() != null) {
            throw new BadRequestException("Parent role applies to parent-child relationships");
        }
        if (edge.getRelationshipType() == RelationshipType.ADOPTIVE_PARENT
                || edge.getRelationshipType() == RelationshipType.ADOPTIVE_CHILD
                || edge.getRelationshipType() == RelationshipType.SIBLING
                || edge.getRelationshipType() == RelationshipType.GRANDPARENT_GRANDCHILD) {
            throw new BadRequestException("Use canonical PARENT_CHILD or a sourced assertion");
        }
        if (edge.getValidFrom() != null) {
            edge.getValidFrom().validate();
        }
        if (edge.getValidUntil() != null) {
            edge.getValidUntil().validate();
        }
        if (edge.getValidFrom() != null
                && edge.getValidUntil() != null
                && edge.getValidFrom().earliest() != null
                && edge.getValidUntil().latest() != null
                && edge.getValidFrom().earliest().isAfter(edge.getValidUntil().latest())) {
            throw new BadRequestException("Relationship end precedes start");
        }
        if (edge.getRelationshipType() != RelationshipType.ANCESTOR_ASSERTION
                && edge.getAssertedGenerations() != null) {
            throw new BadRequestException(
                    "assertedGenerations applies only to ancestor assertions");
        }
    }

    public void validateAll(List<FamilyRelationship> finalEdges) {
        Set<String> roles = new HashSet<>(), canonical = new HashSet<>();
        Map<Long, List<Long>> children = new HashMap<>();
        Map<Long, Integer> degree = new HashMap<>();
        for (var edge : finalEdges) {
            facts(edge, true);
            if (edge.getStatus() != RelationshipStatus.ACCEPTED) {
                edge.setCanonicalKey(null);
                continue;
            }
            if (edge.getRelationshipType() == RelationshipType.PARENT_CHILD
                    && edge.getParentageKind() == ParentageKind.BIOLOGICAL
                    && edge.getParentRole() != ParentRole.UNSPECIFIED
                    && !roles.add(edge.getToMember().getId() + ":" + edge.getParentRole())) {
                conflict("PARENT_CONFLICT", "An accepted biological parent already has this role");
            }
            edge.setCanonicalKey(canonical(edge));
            if (!canonical.add(edge.getCanonicalKey())) {
                conflict("DUPLICATE_RELATIONSHIP", "Accepted relationship already exists");
            }
            if (ancestry(edge)) {
                Long a = edge.getFromMember().getId(), b = edge.getToMember().getId();
                children.computeIfAbsent(a, k -> new ArrayList<>()).add(b);
                degree.putIfAbsent(a, 0);
                degree.merge(b, 1, Integer::sum);
            }
        }
        var queue = new ArrayDeque<Long>();
        degree.forEach(
                (id, n) -> {
                    if (n == 0) {
                        queue.add(id);
                    }
                });
        int count = 0;
        while (!queue.isEmpty()) {
            Long id = queue.remove();
            count++;
            for (Long next : children.getOrDefault(id, List.of())) {
                if (degree.merge(next, -1, Integer::sum) == 0) {
                    queue.add(next);
                }
            }
        }
        if (count != degree.size()) {
            conflict("ANCESTRY_CYCLE", "Relationship would create an ancestry cycle");
        }
    }

    public String canonical(FamilyRelationship edge) {
        String key =
                edge.getRelationshipType()
                        + ":"
                        + edge.getFromMember().getId()
                        + ":"
                        + edge.getToMember().getId();
        if (edge.getRelationshipType() == RelationshipType.PARENT_CHILD) {
            key += ":" + edge.getParentageKind();
            if (edge.getParentageKind() != ParentageKind.BIOLOGICAL) {
                key += ":" + edge.getEpisode();
            }
        }
        if (partnership(edge.getRelationshipType())) {
            key += ":" + edge.getEpisode();
        }
        if (edge.getRelationshipType() == RelationshipType.ANCESTOR_ASSERTION) {
            key += ":" + edge.getAssertedGenerations();
        }
        return key;
    }

    public void validateMemberDates(FamilyMember member) {
        for (FamilyRelationship edge :
                relationships.findByFamilyTreeIdAndStatus(
                        member.getFamilyTree().getId(), RelationshipStatus.ACCEPTED)) {
            if (edge.getRelationshipType() != RelationshipType.PARENT_CHILD) {
                continue;
            }
            if (edge.getFromMember().getId().equals(member.getId())
                    || edge.getToMember().getId().equals(member.getId())) {
                chronology(edge.getFromMember(), edge.getToMember(), edge.getParentageKind());
            }
        }
    }

    private void chronology(FamilyMember parent, FamilyMember child, ParentageKind kind) {
        if (kind != ParentageKind.BIOLOGICAL) {
            return;
        }
        GenealogyDate p =
                parent.getBirthDate() == null
                        ? GenealogyDate.exact(parent.getDateOfBirth())
                        : parent.getBirthDate();
        GenealogyDate c =
                child.getBirthDate() == null
                        ? GenealogyDate.exact(child.getDateOfBirth())
                        : child.getBirthDate();
        if (p != null
                && c != null
                && p.earliest() != null
                && c.latest() != null
                && !p.earliest().isBefore(c.latest())) {
            conflict("PARENT_DATE_CONFLICT", "Biological parent is born on or after child");
        }
    }

    private void conflict(String code, String message) {
        throw new GenealogyException(code, message, HttpStatus.CONFLICT);
    }
}
