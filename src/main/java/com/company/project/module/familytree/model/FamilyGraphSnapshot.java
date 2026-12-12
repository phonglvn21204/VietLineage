package com.company.project.module.familytree.model;

import com.company.project.common.exception.BadRequestException;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.GenealogyDate;
import com.company.project.module.familytree.enums.DatePrecision;
import com.company.project.module.familytree.enums.DateQualifier;
import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.GenealogyCalendar;
import com.company.project.module.familytree.enums.KinshipJuniorAddress;
import com.company.project.module.familytree.enums.KinshipPolicy;
import com.company.project.module.familytree.enums.KinshipTerm;
import com.company.project.module.familytree.enums.KinshipVocabulary;
import com.company.project.module.familytree.enums.LifeStatus;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.PartnershipState;
import com.company.project.module.familytree.enums.RelationshipType;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Immutable authorized facts; no entity collections, accounts, biography or private source text.
 */
public record FamilyGraphSnapshot(
        Long treeId,
        long version,
        KinshipPolicy policy,
        KinshipVocabulary vocabulary,
        KinshipJuniorAddress juniorAddress,
        Map<KinshipTerm, String> termOverrides,
        Map<Long, Node> nodes,
        List<Edge> edges,
        List<Order> siblingOrders,
        boolean limitReached) {
    public FamilyGraphSnapshot {
        vocabulary = vocabulary == null ? KinshipVocabulary.NORTHERN : vocabulary;
        juniorAddress = juniorAddress == null ? KinshipJuniorAddress.CHAU : juniorAddress;
        policy = policy == null ? KinshipPolicy.PARENT_ORDER : policy;
        termOverrides = termOverrides == null ? Map.of() : Map.copyOf(termOverrides);
        nodes = Collections.unmodifiableMap(new LinkedHashMap<>(nodes));
        edges = List.copyOf(edges);
        siblingOrders = List.copyOf(siblingOrders);
    }

    public FamilyGraphSnapshot(
            Long treeId,
            long version,
            KinshipPolicy policy,
            Map<Long, Node> nodes,
            List<Edge> edges,
            List<Order> siblingOrders,
            boolean limitReached) {
        this(
                treeId,
                version,
                policy == null ? KinshipPolicy.PARENT_ORDER : policy,
                KinshipVocabulary.NORTHERN,
                KinshipJuniorAddress.CHAU,
                Map.of(),
                nodes,
                edges,
                siblingOrders,
                limitReached);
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
            String avatarUrl) {
        public Node(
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
                Long mergedIntoId) {
            this(id, fullName, gender, lifeStatus, birthYear, earliestBirth, latestBirth,
                    earliestDeath, latestDeath, archived, mergedIntoId, null);
        }

        /** Display-only projection; archived profiles retain identity and topology, not private facts. */
        public static Node forDisplay(FamilyMember member) {
            if (member.isArchived()) {
                return new Node(member.getId(), "Hồ sơ đã lưu trữ", null, null, null,
                        null, null, null, null, true, null, null);
            }
            return from(member);
        }

        public static Node from(FamilyMember m) {
            var birth =
                    m.getBirthDate() == null
                            ? GenealogyDate.exact(m.getDateOfBirth())
                            : m.getBirthDate();
            var bounds = Bounds.from(birth);
            var death =
                    Bounds.from(
                            m.getDeathDate() == null
                                    ? GenealogyDate.exact(m.getDateOfDeath())
                                    : m.getDeathDate());
            return new Node(
                    m.getId(),
                    m.getFullName(),
                    m.getGender(),
                    m.getLifeStatus(),
                    birth == null ? null : birth.getYear(),
                    bounds == null ? null : bounds.earliest(),
                    bounds == null ? null : bounds.latest(),
                    death == null ? null : death.earliest(),
                    death == null ? null : death.latest(),
                    m.isArchived(),
                    m.getMergedInto() == null ? null : m.getMergedInto().getId(),
                    m.getAvatarUrl());
        }
    }

    public record Bounds(
            GenealogyCalendar calendar,
            DatePrecision precision,
            DateQualifier qualifier,
            LocalDate earliest,
            LocalDate latest) {
        public static Bounds from(GenealogyDate date) {
            if (date == null) {
                return null;
            }
            try {
                date.validate();
                return new Bounds(
                        date.getCalendar(),
                        date.getPrecision(),
                        date.getQualifier(),
                        date.earliest(),
                        date.latest());
            } catch (BadRequestException | DateTimeException ex) {
                return new Bounds(
                        date.getCalendar(), date.getPrecision(), DateQualifier.UNKNOWN, null, null);
            }
        }
    }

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
        public static Edge from(FamilyRelationship e) {
            return new Edge(
                    e.getId(),
                    e.getVersion(),
                    e.getFromMember().getId(),
                    e.getToMember().getId(),
                    e.getRelationshipType(),
                    e.getParentageKind(),
                    e.getParentRole(),
                    e.getPartnershipState(),
                    e.getEpisode(),
                    e.getAssertedGenerations(),
                    Bounds.from(e.getValidFrom()),
                    Bounds.from(e.getValidUntil()));
        }

        public boolean isParent() {
            return type == RelationshipType.PARENT_CHILD;
        }

        public boolean isPartnership() {
            return type == RelationshipType.SPOUSE || type == RelationshipType.PARTNER;
        }
    }

    public record Order(Long parentId, Long olderMemberId, Long youngerMemberId) {}
}
