package com.company.project.module.familytree.service.impl;

import com.company.project.common.exception.BusinessException;
import com.company.project.common.time.BusinessTime;
import com.company.project.module.clan.entity.ClanCommitteeTerm;
import com.company.project.module.clan.enums.ClanTermStatus;
import com.company.project.module.familytree.dto.request.CreateFamilyMemberRequest;
import com.company.project.module.familytree.dto.request.GenealogyImportCommands;
import com.company.project.module.familytree.dto.response.GenealogyImportPreviewResponse;
import com.company.project.module.familytree.entity.FamilyBranch;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.GenealogyImport;
import com.company.project.module.familytree.entity.SiblingOrderAssertion;
import com.company.project.module.familytree.entity.SourceEvidence;
import com.company.project.module.familytree.enums.BranchStatus;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.service.FamilyRelationshipInvariantService;
import com.company.project.module.familytree.support.GenealogyImportAccess;
import com.company.project.module.familytree.support.GenealogyImportInventory;
import com.company.project.module.familytree.support.GenealogyImportProfiles;
import com.company.project.module.familytree.support.VietnameseNameNormalizer;
import com.company.project.module.familytree.support.kinship.VietnamConsanguinityChecker;
import com.company.project.module.familytree.validator.GenealogyImportInput;
import com.company.project.module.subscription.service.SubscriptionEntitlementService;
import com.company.project.module.website.entity.ClanWebsite;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import jakarta.persistence.EntityManager;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
class GenealogyImportPlanning {
    static final Set<String> DEPENDENCIES =
            Set.of(
                    "memberships",
                    "accountLinks",
                    "media",
                    "events",
                    "website",
                    "finance",
                    "subscriptions",
                    "boundaryRelationships");
    private final GenealogyImportInventory inventory;
    private final GenealogyImportAccess access;
    private final GenealogyImportProfiles profiles;
    private final FamilyRelationshipInvariantService invariants;
    private final VietnamConsanguinityChecker consanguinity;
    private final SubscriptionEntitlementService quota;
    private final EntityManager em;
    private final ObjectMapper json;

    JsonNode read(String value) {
        try {
            return value == null ? json.createObjectNode() : json.readTree(value);
        } catch (Exception failure) {
            throw new IllegalStateException("Invalid stored import document", failure);
        }
    }

    <T> T decode(String value, Class<T> type) {
        try {
            return json.treeToValue(read(value), type);
        } catch (Exception failure) {
            throw GenealogyImportInput.invalid();
        }
    }

    String write(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (Exception failure) {
            throw new IllegalStateException("Cannot serialize import document", failure);
        }
    }

    Build build(GenealogyImport r) {
        JsonNode sourceDisclosure = read(r.getSourceDisclosureJson()),
                targetDisclosure = read(r.getTargetDisclosureJson());
        var scope = inventory.scope(r, sourceDisclosure);
        inventory.lockPeople(scope.people());
        Map<String, List<Object>> dependencies = inventory.dependencies(scope.ids());
        List<String> blockers = new ArrayList<>();
        if (scope.people().isEmpty()) {
            blockers.add("EMPTY_SOURCE_SCOPE");
        }
        for (var person : scope.people()) {
            if (person.isArchived()
                    || person.getMergedInto() != null
                    || person.isErasurePending()
                    || person.isDirectIdentifiersRemoved()
                    || person.getImportedToTreeId() != null) {
                blockers.add("SOURCE_MEMBER_UNAVAILABLE:" + person.getId());
            }
        }
        if (Stream.concat(scope.internal().stream(), scope.boundary().stream())
                .anyMatch(
                        e ->
                                e.getStatus() == RelationshipStatus.PROPOSED
                                        || e.getStatus() == RelationshipStatus.DISPUTED)) {
            blockers.add("UNRESOLVED_SOURCE_RELATIONSHIPS");
        }
        Set<String> sourceFields = GenealogyImportProfiles.fields(sourceDisclosure),
                targetFields = GenealogyImportProfiles.fields(targetDisclosure);
        Set<Long> reviewIds = GenealogyImportInventory.ids(targetDisclosure.path("memberIds"));
        List<FamilyMember> targetPeople =
                r.getTargetTreeId() == null ? List.of() : inventory.members(r.getTargetTreeId());
        Map<Long, FamilyMember> targets =
                targetPeople.stream().collect(Collectors.toMap(FamilyMember::getId, m -> m));
        Map<Long, SourceEvidence> evidence =
                evidence(dependencies, sourceDisclosure, targetDisclosure, reviewIds);
        if (r.getTargetTreeId() == null) {
            blockers.add("TARGET_DISCLOSURE_REQUIRED");
        }
        if (!"REVIEW".equals(r.getStatus())) {
            blockers.add("INVITATION_NOT_ACCEPTED");
        }
        GenealogyImportCommands.Plan plan =
                decode(r.getPlanJson(), GenealogyImportCommands.Plan.class);
        if (plan.review() != null) {
            for (var decision : plan.review().decisions()) {
                if (!decision.reviewed()) {
                    blockers.add("IMPORT_MATCH_REVIEW_REQUIRED:" + decision.sourceId());
                }
            }
        }
        if (plan.visibility() != null
                && !Set.of("RESTRICTED", "MEMBERS_ONLY").contains(plan.visibility())) {
            blockers.add("INVALID_TARGET_VISIBILITY");
        }
        if (plan.connection() == null || plan.branch() == null || plan.visibility() == null) {
            blockers.add("IMPORT_PLAN_REQUIRED");
        }
        if (plan.dependencies() == null
                || !plan.dependencies().keySet().equals(DEPENDENCIES)
                || plan.dependencies().values().stream().anyMatch(v -> !"KEEP_SOURCE".equals(v))) {
            blockers.add("DEPENDENCY_DECISIONS_REQUIRED");
        }
        checkDependencies(dependencies, blockers);
        checkOpenRequests(inventory.dependencies(reviewIds), blockers);
        for (var website :
                em.createQuery("select w from ClanWebsite w where w.clan.id=:id", ClanWebsite.class)
                        .setParameter("id", r.getTargetClanId())
                        .getResultList()) {
            var selected = read(website.getSelectionJson());
            boolean exposes =
                    r.getTargetTreeId() != null
                            && (GenealogyImportInventory.ids(selected.path("treeIds"))
                                            .contains(r.getTargetTreeId())
                                    || GenealogyImportInventory.ids(selected.path("guestTreeIds"))
                                            .contains(r.getTargetTreeId()));
            boolean changesPublicProfiles =
                    "MEMBERS_ONLY".equals(plan.visibility())
                            || safe(plan.members()).stream()
                                    .anyMatch(
                                            c ->
                                                    c.targetId() != null
                                                            && c.fields() != null
                                                            && c.fields().values().stream()
                                                                    .anyMatch(
                                                                            f ->
                                                                                    "SOURCE"
                                                                                            .equals(
                                                                                                    f
                                                                                                            .take())));
            if (Boolean.TRUE.equals(website.getIsPublished()) && exposes && changesPublicProfiles) {
                blockers.add("TARGET_WEBSITE_DISCLOSURE_REQUIRES_RESOLUTION");
            }
        }
        var comparison = json.createObjectNode();
        comparison.set(
                "source",
                json.valueToTree(
                        scope.people().stream()
                                .map(m -> profiles.disclosed(m, sourceFields))
                                .toList()));
        comparison.set(
                "target",
                json.valueToTree(
                        targetPeople.stream()
                                .filter(m -> reviewIds.contains(m.getId()))
                                .map(m -> profiles.disclosed(m, targetFields))
                                .toList()));
        comparison.set(
                "evidence",
                json.valueToTree(evidence.values().stream().map(this::evidenceMetadata).toList()));
        List<Map<String, Object>> pairs = candidates(scope, targetPeople);
        var disclosedPairs =
                pairs.stream()
                        .filter(pair -> reviewIds.contains((Long) pair.get("targetId")))
                        .toList();
        comparison.set("duplicatePairs", json.valueToTree(disclosedPairs));
        if (pairs.stream().anyMatch(pair -> !reviewIds.contains((Long) pair.get("targetId")))) {
            blockers.add("TARGET_DUPLICATES_NOT_DISCLOSED");
        }
        Map<Long, FamilyMember> projected = new LinkedHashMap<>();
        Map<Long, CreateFamilyMemberRequest> data = new LinkedHashMap<>();
        Map<Long, GenealogyImportCommands.MemberChoice> choices = new LinkedHashMap<>();
        for (var choice : safe(plan.members())) {
            if (choice.sourceId() == null
                    || choices.put(choice.sourceId(), choice) != null
                    || !scope.ids().contains(choice.sourceId())) {
                blockers.add("INVALID_MEMBER_DECISION");
            }
        }
        Set<Long> targetUses = new HashSet<>();
        if (r.getTargetTreeId() != null) {
            var tree = access.tree(r.getTargetTreeId());
            for (var source : scope.people()) {
                var choice = choices.get(source.getId());
                if (choice == null) {
                    blockers.add("MEMBER_DECISION_REQUIRED:" + source.getId());
                    continue;
                }
                var target = choice.targetId() == null ? null : targets.get(choice.targetId());
                if (choice.targetId() != null
                        && (target == null
                                || !reviewIds.contains(choice.targetId())
                                || !targetUses.add(choice.targetId())
                                || target.isArchived()
                                || target.getMergedInto() != null
                                || target.isErasurePending()
                                || target.isDirectIdentifiersRemoved()
                                || target.getImportedToTreeId() != null)) {
                    blockers.add("TARGET_MEMBER_UNAVAILABLE");
                    continue;
                }
                if (target != null && !targetFields.containsAll(sourceFields)) {
                    blockers.add("TARGET_FIELDS_NOT_DISCLOSED");
                    continue;
                }
                if (target != null) {
                    var connection = plan.connection();
                    boolean anchoredIdentity =
                            connection != null
                                    && "SAME_PERSON".equals(connection.type())
                                    && source.getId().equals(connection.sourceId())
                                    && target.getId().equals(connection.targetId())
                                    && proven(connection.evidenceIds(), evidence);
                    if (plan.review() == null && !anchoredIdentity
                            && (!proven(choice.identityEvidenceIds(), evidence)
                                    || choice.identityReason() == null
                                    || choice.identityReason().isBlank())) {
                        blockers.add("IDENTITY_EVIDENCE_REQUIRED:" + source.getId());
                    }
                }
                ObjectNode value =
                        target == null ? json.createObjectNode() : profiles.profile(target);
                if (target == null) {
                    value.put("lifeStatus", "UNKNOWN");
                    value.put("unknownName", false);
                    if (!Set.of("RESTRICTED", "MEMBERS_ONLY")
                            .contains(plan.visibility() == null ? "" : plan.visibility())) {
                        blockers.add("INVALID_TARGET_VISIBILITY");
                        continue;
                    }
                    value.put("visibility", plan.visibility());
                }
                var sourceValue = profiles.profile(source);
                for (String field : sourceFields) {
                    var decision = choice.fields() == null ? null : choice.fields().get(field);
                    if (target == null) {
                        value.set(field, sourceValue.get(field));
                        continue;
                    }
                    if (decision == null
                            || !Set.of("SOURCE", "TARGET")
                                    .contains(decision.take() == null ? "" : decision.take())) {
                        blockers.add("FIELD_DECISION_REQUIRED:" + source.getId() + ":" + field);
                        continue;
                    }
                    if ("SOURCE".equals(decision.take())) {
                        if (!Objects.equals(sourceValue.get(field), value.get(field))
                                && !proven(decision.evidenceIds(), evidence)) {
                            blockers.add("FIELD_EVIDENCE_REQUIRED:" + source.getId() + ":" + field);
                        }
                        value.set(field, sourceValue.get(field));
                    }
                }
                if (choice.fields() != null
                        && !sourceFields.containsAll(choice.fields().keySet())) {
                    blockers.add("UNDISCLOSED_FIELD_DECISION");
                }
                try {
                    var profile = profiles.validate(value, tree);
                    profile.setGenerationLevel(null);
                    var copy = new FamilyMember();
                    copy.setId(target == null ? -source.getId() : target.getId());
                    copy.setFamilyTree(tree);
                    profiles.apply(copy, profile);
                    projected.put(source.getId(), copy);
                    data.put(source.getId(), profile);
                } catch (BusinessException failure) {
                    blockers.add("MEMBER_PROFILE_CONFLICT:" + source.getId());
                }
            }
        }
        for (var pair : disclosedPairs) {
            Long source = (Long) pair.get("sourceId"), target = (Long) pair.get("targetId");
            var choice = choices.get(source);
            boolean reuse = choice != null && Objects.equals(choice.targetId(), target);
            boolean distinct =
                    safe(plan.distinctPairs()).stream()
                            .anyMatch(
                                    d ->
                                            source.equals(d.sourceId())
                                                    && target.equals(d.targetId())
                                                    && d.reason() != null
                                                    && !d.reason().isBlank());
            if (!reuse && !distinct) {
                blockers.add("DUPLICATE_DECISION_REQUIRED:" + source + ":" + target);
            }
        }
        List<RelationPlan> relations = new ArrayList<>();
        List<FamilyRelationship> finalEdges = new ArrayList<>();
        var destinationEdges =
                r.getTargetTreeId() == null
                        ? List.<FamilyRelationship>of()
                        : inventory.relationships(r.getTargetClanId());
        Map<Long, FamilyMember> replacements =
                projected.values().stream()
                        .filter(m -> m.getId() > 0)
                        .collect(Collectors.toMap(FamilyMember::getId, m -> m));
        for (var edge : destinationEdges) {
            if (edge.getStatus() == RelationshipStatus.ACCEPTED) {
                finalEdges.add(
                        copy(
                                edge,
                                replacements.getOrDefault(
                                        edge.getFromMember().getId(), edge.getFromMember()),
                                replacements.getOrDefault(
                                        edge.getToMember().getId(), edge.getToMember())));
            }
        }
        int existingEdgeCount = finalEdges.size();
        for (var edge : scope.internal()) {
            if (edge.getStatus() == RelationshipStatus.ACCEPTED
                    && projected.containsKey(edge.getFromMember().getId())
                    && projected.containsKey(edge.getToMember().getId())) {
                var copy =
                        copy(
                                edge,
                                projected.get(edge.getFromMember().getId()),
                                projected.get(edge.getToMember().getId()));
                copy.setSourceNote(
                        "Genealogy import " + r.getId() + ", relationship " + edge.getId());
                copy.setDescription(null);
                if (copy.getHistoricalRecordReason() != null) {
                    copy.setHistoricalRecordReason("Historical record imported by agreement " + r.getId()
                            + ", source relationship " + edge.getId());
                }
                addRelation(edge.getId(), copy, finalEdges, relations, blockers);
            }
        }
        connect(
                r,
                plan,
                projected,
                targets,
                replacements,
                evidence,
                relations,
                finalEdges,
                reviewIds,
                blockers);
        try {
            invariants.validateAll(finalEdges);
            invariants.validateNewPartnerships(
                    finalEdges, finalEdges.subList(existingEdgeCount, finalEdges.size()));
        } catch (BusinessException failure) {
            blockers.add(failure.getErrorCode());
        }
        var branchPlans = branchPlans(r, scope, plan, projected, finalEdges, blockers);
        List<SiblingOrderAssertion> orders =
                dependencies.getOrDefault("SiblingOrderAssertion", List.of()).stream()
                        .map(o -> (SiblingOrderAssertion) o)
                        .filter(
                                o ->
                                        scope.ids()
                                                .containsAll(
                                                        List.of(
                                                                o.getParent().getId(),
                                                                o.getOlderMember().getId(),
                                                                o.getYoungerMember().getId())))
                        .toList();
        List<SiblingOrderAssertion> destinationOrders =
                r.getTargetTreeId() == null
                        ? List.of()
                        : em.createQuery(
                                        "select o from SiblingOrderAssertion o where"
                                                + " o.parent.familyTree.clan.id=:id order by o.id",
                                        SiblingOrderAssertion.class)
                                .setParameter("id", r.getTargetClanId())
                                .getResultList();
        if (projected.size() == scope.people().size()) {
            validateOrders(orders, destinationOrders, projected, finalEdges, blockers);
        }
        long count =
                r.getTargetTreeId() == null
                        ? 0
                        : em.createQuery(
                                        "select count(m) from FamilyMember m where"
                                                + " m.familyTree.clan.id=:clan",
                                        Long.class)
                                .setParameter("clan", r.getTargetClanId())
                                .getSingleResult();
        long limit =
                r.getTargetTreeId() == null ? 0 : quota.memberLimitForImport(r.getTargetClanId());
        int newPeople = (int) projected.values().stream().filter(m -> m.getId() < 0).count();
        if (count + newPeople > limit && r.getTargetTreeId() != null) {
            blockers.add("TARGET_MEMBER_QUOTA_EXCEEDED");
        }
        var projection = json.createObjectNode();
        projection.set(
                "members",
                json.valueToTree(
                        projected.entrySet().stream()
                                .map(
                                        e ->
                                                Map.of(
                                                        "sourceId",
                                                        e.getKey(),
                                                        "targetId",
                                                        e.getValue().getId(),
                                                        "visibility",
                                                        e.getValue().getVisibility(),
                                                        "profile",
                                                        profiles.disclosed(
                                                                e.getValue(), sourceFields)))
                                .toList()));
        projection.set(
                "relationships",
                json.valueToTree(
                        relations.stream()
                                .map(e -> relationshipProjection(e, plan.visibility(), finalEdges))
                                .toList()));
        projection.set(
                "branches",
                json.valueToTree(
                        branchPlans.stream()
                                .map(
                                        b ->
                                                Map.of(
                                                        "sourceId",
                                                        b.sourceId() == null ? 0 : b.sourceId(),
                                                        "root",
                                                        b.root() == null ? 0 : b.root().getId(),
                                                        "reuseId",
                                                        b.reuseId() == null ? 0 : b.reuseId(),
                                                        "name",
                                                        b.name(),
                                                        "status",
                                                        b.status(),
                                                        "parentTargetId",
                                                        b.parentTargetId() == null
                                                                ? 0
                                                                : b.parentTargetId(),
                                                        "parentSourceId",
                                                        b.parentSourceId() == null
                                                                ? 0
                                                                : b.parentSourceId()))
                                .toList()));
        projection.put(
                "generationPolicy",
                plan.connection() != null && "UNRESOLVED".equals(plan.connection().type())
                        ? "UNKNOWN_ORIGIN"
                        : "DERIVE_FROM_ACCEPTED_RELATIONSHIPS");
        String hash =
                fingerprint(
                        r,
                        scope,
                        dependencies,
                        targetPeople,
                        destinationEdges,
                        reviewIds,
                        count,
                        limit,
                        projection,
                        data,
                        destinationOrders);
        var deps = json.createObjectNode();
        dependencies.forEach((kind, rows) -> deps.put(kind, rows.size()));
        deps.put("boundaryRelationships", scope.boundary().size());
        var preview =
                new GenealogyImportPreviewResponse(
                        r.getId(),
                        r.getVersion(),
                        hash,
                        blockers.isEmpty(),
                        scope.people().size(),
                        newPeople,
                        projected.size() - newPeople,
                        relations.size(),
                        branchPlans.size(),
                        evidence.size(),
                        count,
                        limit,
                        List.copyOf(new LinkedHashSet<>(blockers)),
                        comparison,
                        projection,
                        deps);
        return new Build(
                scope,
                plan,
                projected,
                data,
                relations,
                branchPlans,
                evidence,
                orders,
                finalEdges,
                preview);
    }

    private Map<Long, SourceEvidence> evidence(
            Map<String, List<Object>> deps, JsonNode source, JsonNode target, Set<Long> ids) {
        Map<Long, SourceEvidence> result = new TreeMap<>();
        Set<Long> shared = GenealogyImportInventory.ids(source.path("evidenceIds"));
        for (Object object : deps.getOrDefault("SourceEvidence", List.of())) {
            var e = (SourceEvidence) object;
            var member = e.getFamilyMember();
            if (shared.contains(e.getId())
                    && !member.isErasurePending()
                    && !member.isDirectIdentifiersRemoved()
                    && !member.isArchived()
                    && member.getMergedInto() == null) {
                result.put(e.getId(), e);
            }
        }
        for (Long id : GenealogyImportInventory.ids(target.path("evidenceIds"))) {
            var e = em.find(SourceEvidence.class, id);
            if (e != null
                    && ids.contains(e.getFamilyMember().getId())
                    && !e.getFamilyMember().isErasurePending()
                    && !e.getFamilyMember().isDirectIdentifiersRemoved()
                    && !e.getFamilyMember().isArchived()) {
                result.put(id, e);
            }
        }
        return result;
    }

    private JsonNode relationshipProjection(RelationPlan plan, String visibility, List<FamilyRelationship> finalEdges) {
        var edge = plan.edge();
        var result = json.createObjectNode();
        result.put("sourceId", plan.sourceId() == null ? 0 : plan.sourceId());
        result.put("reuseId", plan.reuseId() == null ? 0 : plan.reuseId());
        result.put("from", edge.getFromMember().getId());
        result.put("to", edge.getToMember().getId());
        result.put("type", edge.getRelationshipType().name());
        result.set("parentageKind", json.valueToTree(edge.getParentageKind()));
        result.set("parentRole", json.valueToTree(edge.getParentRole()));
        result.set("partnershipState", json.valueToTree(edge.getPartnershipState()));
        result.set("validFrom", json.valueToTree(edge.getValidFrom()));
        result.set("validUntil", json.valueToTree(edge.getValidUntil()));
        result.set("assertedGenerations", json.valueToTree(edge.getAssertedGenerations()));
        result.set("episode", json.valueToTree(edge.getEpisode()));
        result.put("historicalRecord", edge.getHistoricalRecordReason() != null);
        if (RelationshipType.isPartnership(edge.getRelationshipType())) {
            var assessment = consanguinity.assessRelationships(finalEdges,
                    edge.getFromMember().getId(), edge.getToMember().getId());
            result.put("requiresPartnershipReview",
                    assessment.prohibited() || assessment.requiresReview() || assessment.limitReached());
        }
        result.set(
                "visibility",
                json.valueToTree(plan.reuseId() == null ? visibility : edge.getVisibility()));
        return result;
    }

    private String fingerprint(
            GenealogyImport r,
            GenealogyImportInventory.Scope scope,
            Map<String, List<Object>> deps,
            List<FamilyMember> targetPeople,
            List<FamilyRelationship> targetEdges,
            Set<Long> ids,
            long count,
            long limit,
            JsonNode projection,
            Map<Long, CreateFamilyMemberRequest> prepared,
            List<SiblingOrderAssertion> targetOrders) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("policyVersion", "GENEALOGY_IMPORT_V1");
        m.put("preparedProjection", projection);
        m.put("preparedProfiles", prepared);
        m.put("targetOrders", targetOrders.stream().map(inventory::fact).toList());
        m.put("sourceDisclosure", read(r.getSourceDisclosureJson()));
        m.put("targetDisclosure", read(r.getTargetDisclosureJson()));
        m.put("plan", read(r.getPlanJson()));
        m.put("sourceClan", inventory.fact(access.clan(r.getSourceClanId())));
        m.put("targetClan", inventory.fact(access.clan(r.getTargetClanId())));
        m.put("sourcePeople", scope.people().stream().map(inventory::fact).toList());
        m.put(
                "sourceScope",
                Map.of(
                        "treeId",
                        r.getSourceTreeId(),
                        "branchId",
                        r.getSourceBranchId() == null ? 0 : r.getSourceBranchId()));
        m.put(
                "sourceMedia",
                scope.people().stream()
                        .map(
                                person ->
                                        Map.of(
                                                "memberId",
                                                person.getId(),
                                                "assets",
                                                person.getMediaAssets().stream()
                                                        .map(inventory::fact)
                                                        .sorted(
                                                                Comparator.comparing(
                                                                        f ->
                                                                                String.valueOf(
                                                                                        f.get(
                                                                                                "id"))))
                                                        .toList()))
                        .toList());
        m.put("sourceEdges", scope.internal().stream().map(inventory::fact).toList());
        Set<Long> sourceEdgeIds =
                scope.internal().stream()
                        .map(FamilyRelationship::getId)
                        .collect(Collectors.toSet());
        m.put(
                "relationshipEvidence",
                sourceEdgeIds.isEmpty()
                        ? List.of()
                        : em
                                .createQuery(
                                        "select l from RelationshipEvidence l where"
                                                + " l.relationship.id in :ids order by l.id",
                                        Object.class)
                                .setParameter("ids", sourceEdgeIds)
                                .getResultList()
                                .stream()
                                .map(inventory::fact)
                                .toList());
        m.put("boundary", scope.boundary().stream().map(inventory::fact).toList());
        m.put("sourceBranches", scope.branches().stream().map(inventory::fact).toList());
        m.put("targetPeople", targetPeople.stream().map(inventory::fact).toList());
        m.put("targetEdges", targetEdges.stream().map(inventory::fact).toList());
        m.put(
                "targetBranches",
                r.getTargetTreeId() == null
                        ? List.of()
                        : inventory.branches(r.getTargetTreeId()).stream()
                                .map(inventory::fact)
                                .toList());
        m.put("dependencies", dependencyFacts(deps));
        m.put("targetDependencies", dependencyFacts(inventory.dependencies(ids)));
        m.put("sourceTree", inventory.fact(access.tree(r.getSourceTreeId())));
        m.put(
                "targetTree",
                r.getTargetTreeId() == null
                        ? Map.of()
                        : inventory.fact(access.tree(r.getTargetTreeId())));
        m.put("count", count);
        m.put("limit", limit);
        var clans = List.of(r.getSourceClanId(), r.getTargetClanId());
        m.put(
                "memberships",
                em
                        .createQuery(
                                "select m from ClanMembership m where m.clan.id in :ids order by"
                                        + " m.id",
                                Object.class)
                        .setParameter("ids", clans)
                        .getResultList()
                        .stream()
                        .map(inventory::fact)
                        .toList());
        m.put(
                "websites",
                em
                        .createQuery(
                                "select w from ClanWebsite w where w.clan.id in :ids order by w.id",
                                Object.class)
                        .setParameter("ids", clans)
                        .getResultList()
                        .stream()
                        .map(inventory::fact)
                        .toList());
        // Owner identity matters to the plan. Account activity and profile edits do not.
        m.put(
                "owners",
                clans.stream()
                        .map(access::clan)
                        .map(c -> c.getOwner() == null ? null : c.getOwner().getId())
                        .toList());
        return inventory.hash(m);
    }

    private Map<String, Object> dependencyFacts(Map<String, List<Object>> rows) {
        Map<String, Object> result = new TreeMap<>();
        rows.forEach(
                (kind, values) ->
                        result.put(
                                kind,
                                values.stream()
                                        .map(inventory::fact)
                                        .sorted(
                                                Comparator.comparing(
                                                        f -> String.valueOf(f.get("id"))))
                                        .toList()));
        return result;
    }

    List<Map<String, Object>> candidates(
            GenealogyImportInventory.Scope scope, List<FamilyMember> targets) {
        Map<String, List<FamilyMember>> targetsByName = new HashMap<>();
        for (var target : targets) {
            if (target.isArchived() || target.getMergedInto() != null
                    || target.isErasurePending() || target.isDirectIdentifiersRemoved()) {
                continue;
            }
            String name = VietnameseNameNormalizer.display(target.getFullName()).toLowerCase(Locale.ROOT);
            if (name != null && !name.isBlank()) {
                targetsByName.computeIfAbsent(name, key -> new ArrayList<>()).add(target);
            }
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (var source : scope.people()) {
            String name = VietnameseNameNormalizer.display(source.getFullName()).toLowerCase(Locale.ROOT);
            if (source.isUnknownName()
                    || source.isArchived()
                    || source.getMergedInto() != null
                    || source.isErasurePending()
                    || source.isDirectIdentifiersRemoved()
                    || name.isBlank()) {
                continue;
            }
            for (var target : targetsByName.getOrDefault(name, List.of())) {
                result.add(Map.of("sourceId", source.getId(), "targetId", target.getId()));
                if (result.size() > 10000) {
                    GenealogyImportAccess.conflict("IMPORT_DUPLICATE_LIMIT");
                }
            }
        }
        return result;
    }

    private JsonNode evidenceMetadata(SourceEvidence e) {
        var n = json.createObjectNode();
        n.put("id", e.getId());
        n.put("version", e.getVersion());
        n.put("memberId", e.getFamilyMember().getId());
        n.put("title", e.getTitle());
        n.put("description", e.getDescription());
        n.put("sourceType", e.getSourceType());
        n.put("sourceUrl", e.getSourceUrl());
        n.put("privateFileKeptAtSource", e.getPrivateObjectKey() != null || e.getFileUrl() != null);
        return n;
    }

    private boolean proven(List<Long> ids, Map<Long, SourceEvidence> allowed) {
        return ids != null && !ids.isEmpty() && allowed.keySet().containsAll(ids);
    }

    private void checkDependencies(Map<String, List<Object>> deps, List<String> blockers) {
        LocalDateTime businessNow = BusinessTime.nowVietnam();
        checkOpenRequests(deps, blockers);
        for (Object row : deps.getOrDefault("TreeNavigationLink", List.of())) {
            var values = inventory.fact(row);
            if (!"REVOKED".equals(String.valueOf(values.get("status")))
                    && ((Instant) values.get("expiresAt")).isAfter(Instant.now())) {
                blockers.add("NAVIGATION_LINK_REQUIRES_RESOLUTION");
            }
        }
        if (!deps.getOrDefault("ClanHeritageProfile", List.of()).isEmpty()) {
            blockers.add("HERITAGE_REFERENCE_REQUIRES_RESOLUTION");
        }
        for (Object row : deps.getOrDefault("ClanCommitteeMembership", List.of())) {
            var values = inventory.fact(row);
            var term = em.find(ClanCommitteeTerm.class, values.get("term"));
            var end = (LocalDate) values.get("endDate");
            if (term.getStatus() != ClanTermStatus.PAST
                    && (end == null || !end.isBefore(businessNow.toLocalDate()))) {
                blockers.add("COMMITTEE_REFERENCE_REQUIRES_RESOLUTION");
            }
        }
        // KEEP_SOURCE events retain their source profile as an imported historical reference.
        // Their status and dates do not prevent moving the genealogy.
    }

    private void checkOpenRequests(Map<String, List<Object>> deps, List<String> blockers) {
        for (Object row : deps.getOrDefault("ChangeProposal", List.of())) {
            if (Set.of("DRAFT", "PENDING")
                    .contains(String.valueOf(inventory.fact(row).get("status")))) {
                blockers.add("OPEN_CHANGE_PROPOSALS");
            }
        }
        for (Object row : deps.getOrDefault("MemberPrivacyRequest", List.of())) {
            if (!"COMPLETED".equals(String.valueOf(inventory.fact(row).get("status")))) {
                blockers.add("OPEN_PRIVACY_REQUESTS");
            }
        }
    }

    FamilyRelationship copy(FamilyRelationship s, FamilyMember from, FamilyMember to) {
        var e = new FamilyRelationship();
        e.setId(s.getId());
        e.setVersion(s.getVersion());
        e.setFamilyTree(from.getFamilyTree());
        e.setFromMember(from);
        e.setToMember(to);
        e.setRelationshipType(s.getRelationshipType());
        e.setParentRole(s.getParentRole());
        e.setParentageKind(s.getParentageKind());
        e.setStatus(s.getStatus());
        e.setVisibility(s.getVisibility());
        e.setPartnershipState(s.getPartnershipState());
        e.setValidFrom(s.getValidFrom());
        e.setValidUntil(s.getValidUntil());
        e.setAssertedGenerations(s.getAssertedGenerations());
        e.setEpisode(s.getEpisode());
        e.setSourceNote(s.getSourceNote());
        e.setHistoricalRecordReason(s.getHistoricalRecordReason());
        e.setDescription(s.getDescription());
        normalize(e);
        return e;
    }

    void normalize(FamilyRelationship e) {
        if (RelationshipType.isPartnership(e.getRelationshipType())
                && e.getFromMember().getId() > e.getToMember().getId()) {
            var from = e.getFromMember();
            e.setFromMember(e.getToMember());
            e.setToMember(from);
            e.setFamilyTree(e.getFromMember().getFamilyTree());
        }
    }

    private void addRelation(
            Long source,
            FamilyRelationship e,
            List<FamilyRelationship> all,
            List<RelationPlan> plans,
            List<String> blockers) {
        normalize(e);
        var same =
                all.stream()
                        .filter(a -> invariants.canonicalKey(a).equals(invariants.canonicalKey(e)))
                        .findFirst();
        if (same.isPresent()) {
            var old = same.get();
            if (old.getParentRole() != e.getParentRole()
                    || old.getPartnershipState() != e.getPartnershipState()
                    || !Objects.equals(
                            json.valueToTree(old.getValidFrom()),
                            json.valueToTree(e.getValidFrom()))
                    || !Objects.equals(
                            json.valueToTree(old.getValidUntil()),
                            json.valueToTree(e.getValidUntil()))) {
                blockers.add("RELATIONSHIP_FACT_CONFLICT");
            }
            plans.add(new RelationPlan(source, old.getId(), old));
        } else {
            e.setId(null);
            all.add(e);
            plans.add(new RelationPlan(source, null, e));
        }
    }

    private void connect(
            GenealogyImport r,
            GenealogyImportCommands.Plan p,
            Map<Long, FamilyMember> projected,
            Map<Long, FamilyMember> targets,
            Map<Long, FamilyMember> replacements,
            Map<Long, SourceEvidence> evidence,
            List<RelationPlan> relations,
            List<FamilyRelationship> edges,
            Set<Long> review,
            List<String> blockers) {
        var c = p.connection();
        if (c == null) {
            return;
        }
        if ("FOREST".equals(c.type()) && p.review() != null) {
            return;
        }
        FamilyMember source = projected.get(c.sourceId()), target = targets.get(c.targetId());
        if (!Set.of("SAME_PERSON", "PARENT_CHILD", "UNRESOLVED")
                .contains(c.type() == null ? "" : c.type())) {
            blockers.add("INVALID_CONNECTION");
            return;
        }
        if (source == null || target == null || !review.contains(target.getId())) {
            blockers.add("CONNECTION_OUTSIDE_DISCLOSURE");
            return;
        }
        if ("SAME_PERSON".equals(c.type())) {
            if (!source.getId().equals(target.getId()) || !proven(c.evidenceIds(), evidence)) {
                blockers.add("IDENTITY_CONNECTION_UNCONFIRMED");
            }
        } else if ("PARENT_CHILD".equals(c.type())) {
            if (!proven(c.evidenceIds(), evidence)) {
                blockers.add("CONNECTION_EVIDENCE_REQUIRED");
            }
            try {
                var e = new FamilyRelationship();
                e.setFamilyTree(access.tree(r.getTargetTreeId()));
                e.setFromMember(replacements.getOrDefault(target.getId(), target));
                e.setToMember(source);
                e.setRelationshipType(RelationshipType.PARENT_CHILD);
                e.setStatus(RelationshipStatus.ACCEPTED);
                e.setParentRole(ParentRole.valueOf(c.role()));
                e.setParentageKind(ParentageKind.valueOf(c.kind()));
                if (e.getParentageKind() != ParentageKind.BIOLOGICAL) {
                    e.setEpisode("genealogy-import-" + r.getId());
                }
                e.setVisibility(GenealogyVisibility.valueOf(p.visibility()));
                e.setSourceNote("Genealogy import " + r.getId());
                addRelation(null, e, edges, relations, blockers);
            } catch (IllegalArgumentException | NullPointerException failure) {
                blockers.add("INVALID_PARENT_CONNECTION");
            }
        } else if (c.note() == null || c.note().isBlank()) {
            blockers.add("UNRESOLVED_ORIGIN_NOTE_REQUIRED");
        }
    }

    private List<BranchPlan> branchPlans(
            GenealogyImport r,
            GenealogyImportInventory.Scope scope,
            GenealogyImportCommands.Plan p,
            Map<Long, FamilyMember> people,
            List<FamilyRelationship> edges,
            List<String> blockers) {
        List<BranchPlan> result = new ArrayList<>();
        if (p.branch() == null || r.getTargetTreeId() == null) {
            return result;
        }
        var at = p.branch();
        var root = people.get(at.rootSourceMemberId());
        if (root == null) {
            blockers.add("BRANCH_ROOT_OUTSIDE_SCOPE");
            return result;
        }
        var existing = inventory.branches(r.getTargetTreeId());
        var anchored =
                existing.stream()
                        .filter(
                                b ->
                                        b.getRootMember() != null
                                                && b.getRootMember().getId().equals(root.getId()))
                        .findFirst();
        FamilyBranch reuse =
                at.existingBranchId() == null
                        ? null
                        : existing.stream()
                                .filter(b -> b.getId().equals(at.existingBranchId()))
                                .findFirst()
                                .orElse(null);
        if (anchored.isPresent()
                && (reuse == null || !reuse.getId().equals(anchored.get().getId()))) {
            blockers.add("BRANCH_ROOT_ALREADY_USED");
        }
        if (at.existingBranchId() != null
                && (reuse == null
                        || reuse.getRootMember() == null
                        || !reuse.getRootMember().getId().equals(root.getId())
                        || reuse.getStatus() != BranchStatus.ACTIVE)) {
            blockers.add("INVALID_EXISTING_BRANCH");
        }
        if (reuse != null
                && at.parentBranchId() != null
                && (reuse.getParentBranch() == null
                        || !at.parentBranchId().equals(reuse.getParentBranch().getId()))) {
            blockers.add("EXISTING_BRANCH_PLACEMENT_UNCHANGED");
        }
        Long parentId =
                reuse == null
                        ? at.parentBranchId()
                        : reuse.getParentBranch() == null ? null : reuse.getParentBranch().getId();
        var parent =
                parentId == null
                        ? null
                        : existing.stream()
                                .filter(b -> b.getId().equals(parentId))
                                .findFirst()
                                .orElse(null);
        if (at.parentBranchId() != null
                && (parent == null || parent.getStatus() != BranchStatus.ACTIVE)) {
            blockers.add("INVALID_TARGET_PARENT_BRANCH");
        }
        if (parent != null
                && parent.getRootMember() != null
                && !reachable(parent.getRootMember().getId(), root.getId(), edges)) {
            blockers.add("BRANCH_ROOT_NOT_DESCENDANT");
        }
        String name = reuse == null ? at.name() : reuse.getName();
        if (name == null || name.isBlank() || name.length() > 255) {
            blockers.add("BRANCH_NAME_REQUIRED");
            name = "Imported branch";
        }
        Long sourceRoot =
                scope.branches().stream()
                        .filter(
                                b ->
                                        b.getRootMember() != null
                                                && b.getRootMember()
                                                        .getId()
                                                        .equals(at.rootSourceMemberId()))
                        .map(FamilyBranch::getId)
                        .findFirst()
                        .orElse(null);
        if (reuse != null
                && (reuse.getRootMember() == null
                        || !reuse.getRootMember().getId().equals(root.getId()))) {
            blockers.add("INVALID_EXISTING_BRANCH");
            return result;
        }
        result.add(
                new BranchPlan(
                        sourceRoot,
                        root,
                        reuse == null ? null : reuse.getId(),
                        parent == null ? null : parent.getId(),
                        null,
                        name,
                        BranchStatus.ACTIVE));
        for (var b : scope.branches()) {
            if (Objects.equals(b.getId(), sourceRoot)) {
                continue;
            }
            FamilyMember member =
                    b.getRootMember() == null ? null : people.get(b.getRootMember().getId());
            if (b.getRootMember() != null && member == null) {
                blockers.add("SOURCE_BRANCH_ROOT_EXCLUDED");
                continue;
            }
            var match =
                    member == null
                            ? null
                            : existing.stream()
                                    .filter(
                                            a ->
                                                    a.getRootMember() != null
                                                            && a.getRootMember()
                                                                    .getId()
                                                                    .equals(member.getId()))
                                    .findFirst()
                                    .orElse(null);
            if (match != null && match.getStatus() != BranchStatus.ACTIVE) {
                blockers.add("ARCHIVED_BRANCH_ROOT_IN_USE");
            }
            Long parentSource =
                    b.getParentBranch() != null
                                    && scope.branches().stream()
                                            .anyMatch(
                                                    a ->
                                                            a.getId()
                                                                    .equals(
                                                                            b.getParentBranch()
                                                                                    .getId()))
                            ? b.getParentBranch().getId()
                            : null;
            result.add(
                    new BranchPlan(
                            b.getId(),
                            member,
                            match == null ? null : match.getId(),
                            match != null && match.getParentBranch() != null
                                    ? match.getParentBranch().getId()
                                    : null,
                            match == null ? parentSource : null,
                            b.getName(),
                            match == null ? b.getStatus() : match.getStatus()));
        }
        for (var branch : result) {
            var parentPlan =
                    result.stream()
                            .filter(
                                    a ->
                                            Objects.equals(a.sourceId(), branch.parentSourceId())
                                                    && branch.parentSourceId() != null)
                            .findFirst();
            var existingParent =
                    existing.stream()
                            .filter(a -> Objects.equals(a.getId(), branch.parentTargetId()))
                            .findFirst();
            FamilyMember parentRoot =
                    parentPlan
                            .map(BranchPlan::root)
                            .orElseGet(
                                    () ->
                                            existingParent
                                                    .map(FamilyBranch::getRootMember)
                                                    .orElse(null));
            if (parentRoot != null
                    && branch.root() != null
                    && !reachable(parentRoot.getId(), branch.root().getId(), edges)) {
                blockers.add("BRANCH_ROOT_NOT_DESCENDANT");
            }
            BranchStatus parentStatus =
                    parentPlan
                            .map(BranchPlan::status)
                            .orElseGet(
                                    () ->
                                            existingParent
                                                    .map(FamilyBranch::getStatus)
                                                    .orElse(BranchStatus.ACTIVE));
            if (branch.status() == BranchStatus.ACTIVE && parentStatus == BranchStatus.ARCHIVED) {
                blockers.add("ACTIVE_BRANCH_UNDER_ARCHIVED_PARENT");
            }
        }
        if (existing.size() + result.stream().filter(b -> b.reuseId() == null).count() > 1000) {
            blockers.add("BRANCH_LIMIT_REACHED");
        }
        return result;
    }

    private boolean reachable(Long from, Long to, List<FamilyRelationship> edges) {
        Set<Long> seen = new HashSet<>();
        ArrayDeque<Long> queue = new ArrayDeque<>();
        queue.add(from);
        while (!queue.isEmpty()) {
            Long id = queue.remove();
            if (!seen.add(id)) {
                continue;
            }
            for (var e : edges) {
                if (e.getStatus() == RelationshipStatus.ACCEPTED
                        && e.getRelationshipType() == RelationshipType.PARENT_CHILD
                        && e.getFromMember().getId().equals(id)) {
                    if (e.getToMember().getId().equals(to)) {
                        return true;
                    }
                    queue.add(e.getToMember().getId());
                }
            }
        }
        return false;
    }

    private void validateOrders(
            List<SiblingOrderAssertion> orders,
            List<SiblingOrderAssertion> destinationOrders,
            Map<Long, FamilyMember> people,
            List<FamilyRelationship> edges,
            List<String> blockers) {
        Map<Long, Map<Long, Set<Long>>> groups = new HashMap<>();
        List<List<Long>> decisions = new ArrayList<>();
        for (var existing : destinationOrders) {
            decisions.add(
                    List.of(
                            existing.getParent().getId(),
                            existing.getOlderMember().getId(),
                            existing.getYoungerMember().getId()));
        }
        for (var order : orders) {
            Long older = people.get(order.getOlderMember().getId()).getId(),
                    younger = people.get(order.getYoungerMember().getId()).getId();
            Long parent = people.get(order.getParent().getId()).getId();
            decisions.add(List.of(parent, older, younger));
        }
        for (var decision : decisions) {
            Long parent = decision.get(0), older = decision.get(1), younger = decision.get(2);
            if (older.equals(younger)
                    || !direct(parent, older, edges)
                    || !direct(parent, younger, edges)) {
                blockers.add("SIBLING_ORDER_CONFLICT");
            }
            groups.computeIfAbsent(parent, k -> new HashMap<>())
                    .computeIfAbsent(older, k -> new HashSet<>())
                    .add(younger);
        }
        for (var ordering : groups.values()) {
            for (Long start : ordering.keySet()) {
                Set<Long> seen = new HashSet<>();
                ArrayDeque<Long> queue = new ArrayDeque<>(ordering.get(start));
                while (!queue.isEmpty()) {
                    Long id = queue.remove();
                    if (id.equals(start)) {
                        blockers.add("SIBLING_ORDER_CYCLE");
                        break;
                    }
                    if (seen.add(id)) {
                        queue.addAll(ordering.getOrDefault(id, Set.of()));
                    }
                }
            }
        }
    }

    private boolean direct(Long parent, Long child, List<FamilyRelationship> edges) {
        return edges.stream()
                .anyMatch(
                        e ->
                                e.getRelationshipType() == RelationshipType.PARENT_CHILD
                                        && e.getFromMember().getId().equals(parent)
                                        && e.getToMember().getId().equals(child));
    }

    private static <T> List<T> safe(List<T> value) {
        return value == null ? List.of() : value;
    }

    record RelationPlan(Long sourceId, Long reuseId, FamilyRelationship edge) {}

    record BranchPlan(
            Long sourceId,
            FamilyMember root,
            Long reuseId,
            Long parentTargetId,
            Long parentSourceId,
            String name,
            BranchStatus status) {}

    record Build(
            GenealogyImportInventory.Scope scope,
            GenealogyImportCommands.Plan plan,
            Map<Long, FamilyMember> people,
            Map<Long, CreateFamilyMemberRequest> profiles,
            List<RelationPlan> relations,
            List<BranchPlan> branches,
            Map<Long, SourceEvidence> evidence,
            List<SiblingOrderAssertion> orders,
            List<FamilyRelationship> finalEdges,
            GenealogyImportPreviewResponse preview) {}
}
