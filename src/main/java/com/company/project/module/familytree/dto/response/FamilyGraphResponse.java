package com.company.project.module.familytree.dto.response;

import com.company.project.module.familytree.enums.DatePrecision;
import com.company.project.module.familytree.enums.DateQualifier;
import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.GenealogyCalendar;
import com.company.project.module.familytree.enums.GraphDirection;
import com.company.project.module.familytree.enums.LifeStatus;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.PartnershipState;
import com.company.project.module.familytree.enums.RelationshipType;

import java.time.LocalDate;
import java.util.List;

public record FamilyGraphResponse(
        Long treeId,
        long version,
        Long focusMemberId,
        GraphDirection direction,
        int depth,
        List<Node> nodes,
        List<Edge> edges,
        boolean limitReached,
        boolean hasMore,
        String completeness) {
    public FamilyGraphResponse {
        nodes = List.copyOf(nodes);
        edges = List.copyOf(edges);
    }

    public record Node(
            Long id,
            String fullName,
            Gender gender,
            LifeStatus lifeStatus,
            Integer birthYear,
            LocalDate earliestBirth,
            LocalDate latestBirth,
            LocalDate earliestDeath,
            LocalDate latestDeath,
            boolean archived,
            Long mergedIntoId,
            String avatarUrl) {}

    public record Bounds(
            GenealogyCalendar calendar,
            DatePrecision precision,
            DateQualifier qualifier,
            LocalDate earliest,
            LocalDate latest) {}

    public record Edge(
            Long id,
            long version,
            Long fromMemberId,
            Long toMemberId,
            RelationshipType type,
            ParentageKind kind,
            ParentRole role,
            PartnershipState partnershipState,
            String episode,
            Integer assertedGenerations,
            Bounds validFrom,
            Bounds validUntil) {
        public boolean isParent() {
            return type == RelationshipType.PARENT_CHILD;
        }

        public boolean isPartnership() {
            return type == RelationshipType.SPOUSE || type == RelationshipType.PARTNER;
        }
    }
}
