package com.company.project.module.familytree.service.impl;

import com.company.project.common.exception.BadRequestException;
import com.company.project.common.exception.BusinessException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.clan.repository.ClanHeritageProfileRepository;
import com.company.project.module.familytree.dto.request.CreateFamilyMemberRequest;
import com.company.project.module.familytree.dto.request.MemberMergeRequest;
import com.company.project.module.familytree.dto.response.FamilyMemberResponse;
import com.company.project.module.familytree.dto.response.MemberMergePreviewResponse;
import com.company.project.module.familytree.dto.response.MemberMergeResponse;
import com.company.project.module.familytree.entity.ChangeProposal;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.MemberAccountLink;
import com.company.project.module.familytree.entity.MemberMergeRecord;
import com.company.project.module.familytree.entity.MemberName;
import com.company.project.module.familytree.entity.SiblingOrderAssertion;
import com.company.project.module.familytree.enums.AccountLinkStatus;
import com.company.project.module.familytree.enums.ChangeProposalStatus;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.exception.GenealogyException;
import com.company.project.module.familytree.mapper.FamilyMemberMapper;
import com.company.project.module.familytree.mapper.FamilyRelationshipMapper;
import com.company.project.module.familytree.model.FamilyGraphSnapshot;
import com.company.project.module.familytree.repository.ChangeProposalRepository;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.familytree.repository.FamilyBranchRepository;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import com.company.project.module.familytree.repository.MemberAccountLinkRepository;
import com.company.project.module.familytree.repository.MemberMergeRecordRepository;
import com.company.project.module.familytree.repository.MemberNameRepository;
import com.company.project.module.familytree.repository.SiblingOrderAssertionRepository;
import com.company.project.module.familytree.repository.SourceEvidenceRepository;
import com.company.project.module.familytree.service.FamilyMemberService;
import com.company.project.module.familytree.service.MemberLifecycleService;
import com.company.project.module.familytree.support.FamilyTreeAuthorization;
import com.company.project.module.familytree.support.GenealogyAudit;
import com.company.project.module.familytree.support.kinship.VietnamConsanguinityChecker;
import com.company.project.module.familytree.support.VietnameseNameNormalizer;
import com.company.project.module.familytree.service.FamilyRelationshipInvariantService;
import com.company.project.module.familytree.validator.MemberProfileValidator;
import com.company.project.module.familytree.validator.MergeRequestValidator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class MemberLifecycleServiceImpl implements MemberLifecycleService {
    private final FamilyTreeAuthorization auth;
    private final ClanAuthorization caller;
    private final ClanHeritageProfileRepository heritageProfiles;
    private final FamilyBranchRepository branches;
    private final FamilyMemberRepository members;
    private final FamilyRelationshipRepository edges;
    private final SiblingOrderAssertionRepository orders;
    private final MemberNameRepository names;
    private final SourceEvidenceRepository evidence;
    private final MemberAccountLinkRepository links;
    private final ChangeProposalRepository proposals;
    private final MemberMergeRecordRepository recoveries;
    private final FamilyMemberService profiles;
    private final FamilyMemberMapper memberMapper;
    private final FamilyRelationshipMapper edgeMapper;
    private final FamilyRelationshipInvariantService relationshipInvariants;
    private final MemberProfileValidator profileValidator;
    private final GenealogyAudit audit;
    private final VietnamConsanguinityChecker consanguinity;
    private final ObjectMapper json;

    private FamilyMember member(Long treeId, Long id) {
        return members.findByIdAndFamilyTreeId(id, treeId)
                .orElseThrow(() -> new ResourceNotFoundException("FamilyMember", id));
    }

    @Override
    @Transactional
    public FamilyMemberResponse archive(Long treeId, Long id, long version, boolean archived) {
        var tree = auth.lockTreeForWrite(treeId);
        var m = member(treeId, id);
        m.requireEditableGenealogy();
        if (m.getVersion() != version) {
            conflict("VERSION_CONFLICT");
        }
        if (m.getMergedInto() != null) {
            conflict("MEMBER_MERGED");
        }
        if (m.isArchived() == archived) {
            conflict("MEMBER_STATE_UNCHANGED");
        }
        if (m.isErasurePending() || m.isDirectIdentifiersRemoved()) {
            conflict("PRIVACY_REMOVAL_CANNOT_RESTORE");
        }
        if (!archived) {
            relationshipInvariants.validateMemberDates(m);
        }
        m.setArchived(archived);
        m.setArchivedAt(archived ? LocalDateTime.now() : null);
        m.setUpdatedAt(LocalDateTime.now());
        tree.setUpdatedAt(LocalDateTime.now());
        members.flush();
        audit.record(tree, archived ? "ARCHIVE" : "RESTORE", "MEMBER", id, version, m.getVersion());
        return profiles.getMemberById(id);
    }

    private Plan plan(FamilyTree tree, Long sourceId, Long targetId, Set<String> preferred) {
        MergeRequestValidator.checkDistinct(sourceId, targetId);
        MergeRequestValidator.checkPreferredFields(preferred);
        var source = member(tree.getId(), sourceId);
        var target = member(tree.getId(), targetId);
        if (source.isArchived()
                || target.isArchived()
                || source.getMergedInto() != null
                || target.getMergedInto() != null) {
            conflict("MEMBER_INACTIVE");
        }
        var data = profile(target);
        var src = json.valueToTree(profile(source));
        var dst = (ObjectNode) json.valueToTree(data);
        for (String field : preferred) {
            dst.set(field, src.get(field));
            if (field.equals("birthDate")) {
                dst.set("dateOfBirth", src.get("dateOfBirth"));
            }
            if (field.equals("deathDate")) {
                dst.set("dateOfDeath", src.get("dateOfDeath"));
            }
        }
        try {
            data = json.treeToValue(dst, CreateFamilyMemberRequest.class);
        } catch (Exception ex) {
            throw new BadRequestException("Invalid merge profile");
        }
        data.setVisibility(restrict(source.getVisibility(), target.getVisibility()));
        var failures = new ArrayList<String>();
        if (branches.existsByRootMemberId(sourceId) || branches.existsByRootMemberId(targetId)) {
            failures.add("BRANCH_ROOT_IN_USE");
        }
        if (heritageProfiles.existsByFounderMemberId(sourceId)) {
            failures.add("HERITAGE_FOUNDER_IN_USE");
        }
        try {
            profileValidator.validate(data);
        } catch (BadRequestException ex) {
            failures.add("PROFILE_INVALID");
        }
        var candidate = memberMapper.toEntity(data);
        candidate.setId(targetId);
        candidate.setFamilyTree(tree);
        var page =
                edges.findAll(
                        (r, q, cb) ->
                                cb.and(
                                        cb.equal(r.get("familyTree").get("clan").get("id"), tree.getClan().getId()),
                                        cb.or(
                                                cb.equal(
                                                        r.get("status"),
                                                        RelationshipStatus.ACCEPTED),
                                                cb.equal(r.get("fromMember").get("id"), sourceId),
                                                cb.equal(r.get("toMember").get("id"), sourceId))),
                        PageRequest.of(0, 20_000, Sort.by("id")));
        if (page.getTotalElements() > 20_000) {
            conflict("MERGE_LIMIT_REACHED");
        }
        var originals = page.getContent();
        var projected = new ArrayList<FamilyRelationship>();
        var keys = new LinkedHashMap<String, FamilyRelationship>();
        for (var original : originals) {
            var e =
                    FamilyRelationship.builder()
                            .id(original.getId())
                            .version(original.getVersion())
                            .build();
            edgeMapper.copy(original, e);
            if (e.getFromMember().getId().equals(sourceId)
                    || e.getFromMember().getId().equals(targetId)) {
                e.setFromMember(candidate);
            }
            if (e.getToMember().getId().equals(sourceId)
                    || e.getToMember().getId().equals(targetId)) {
                e.setToMember(candidate);
            }
            if ((RelationshipType.isPartnership(e.getRelationshipType())
                            || e.getRelationshipType() == RelationshipType.SIBLING_ASSERTION)
                    && e.getFromMember().getId() > e.getToMember().getId()) {
                var swap = e.getFromMember();
                e.setFromMember(e.getToMember());
                e.setToMember(swap);
            }
            e.setFamilyTree(e.getFromMember().getFamilyTree());
            if (e.getStatus() == RelationshipStatus.ACCEPTED) {
                String key = relationshipInvariants.canonicalKey(e);
                var duplicate = keys.putIfAbsent(key, e);
                if (duplicate != null) {
                    duplicate.setVisibility(restrict(duplicate.getVisibility(), e.getVisibility()));
                    e.setStatus(RelationshipStatus.DISPUTED);
                    e.setCanonicalKey(null);
                }
            }
            projected.add(e);
        }
        // Only same-clan edges may be rewired without a separate agreement.
        if (source.getOutgoingRelationships().stream()
                        .anyMatch(
                                e ->
                                        e.getFamilyTree() == null
                                                || !tree.getClan().getId().equals(e.getFamilyTree().getClan().getId()))
                || source.getIncomingRelationships().stream()
                        .anyMatch(
                                e ->
                                        e.getFamilyTree() == null
                                                || !tree.getClan().getId()
                                                        .equals(e.getFamilyTree().getClan().getId()))) {
            failures.add("MERGE_LEGACY_RELATIONSHIP_REQUIRES_REVIEW");
        }
        try {
            relationshipInvariants.validateAll(projected);
            var changedPartnerships = new ArrayList<FamilyRelationship>();
            for (int i = 0; i < originals.size(); i++) {
                var old = originals.get(i);
                var next = projected.get(i);
                if (!Objects.equals(old.getFromMember().getId(), next.getFromMember().getId())
                        || !Objects.equals(old.getToMember().getId(), next.getToMember().getId())) {
                    changedPartnerships.add(next);
                }
            }
            relationshipInvariants.validateNewPartnerships(projected, changedPartnerships);
        } catch (BadRequestException ex) {
            failures.add("MERGE_SELF_OR_INVALID_RELATIONSHIP");
        } catch (BusinessException ex) {
            failures.add(ex.getErrorCode());
        }
        var orderPage =
                orders.findAll(
                        (r, q, cb) ->
                                cb.equal(r.get("parent").get("familyTree").get("id"), tree.getId()),
                        PageRequest.of(0, 10_000, Sort.by("id")));
        if (orderPage.getTotalElements() > 10_000) {
            conflict("MERGE_LIMIT_REACHED");
        }
        var projectedOrders =
                orderPage.stream()
                        .map(
                                o ->
                                        new FamilyGraphSnapshot.Order(
                                                replace(o.getParent().getId(), sourceId, targetId),
                                                replace(
                                                        o.getOlderMember().getId(),
                                                        sourceId,
                                                        targetId),
                                                replace(
                                                        o.getYoungerMember().getId(),
                                                        sourceId,
                                                        targetId)))
                        .toList();
        if (!validOrders(projectedOrders)) {
            failures.add("MERGE_ORDER_CONFLICT");
        }
        if (source.getRelatedEvents().stream()
                .anyMatch(e -> !e.getClan().getId().equals(tree.getClan().getId()))) {
            failures.add("MERGE_FOREIGN_EVENT_REFERENCE");
        }
        var counts = new LinkedHashMap<String, Long>();
        counts.put("aliases", (long) source.getNames().size());
        counts.put("evidence", (long) source.getEvidences().size());
        counts.put(
                "relationships",
                originals.stream()
                        .filter(
                                e ->
                                        e.getFromMember().getId().equals(sourceId)
                                                || e.getToMember().getId().equals(sourceId))
                        .count());
        counts.put(
                "siblingOrders",
                orderPage.stream()
                        .filter(
                                o ->
                                        o.getParent().getId().equals(sourceId)
                                                || o.getOlderMember().getId().equals(sourceId)
                                                || o.getYoungerMember().getId().equals(sourceId))
                        .count());
        counts.put("media", (long) source.getMediaAssets().size());
        counts.put("events", (long) source.getRelatedEvents().size());
        counts.put(
                "duplicateSuggestions",
                (long) source.getSourceSuggestions().size()
                        + source.getDuplicateSuggestions().size());
        boolean revoke = links.existsByConfirmedMemberId(sourceId);
        return new Plan(
                source,
                target,
                data,
                originals,
                projected,
                orderPage.getContent(),
                projectedOrders,
                counts,
                List.copyOf(failures),
                revoke);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public MemberMergePreviewResponse preview(
            Long treeId, Long sourceId, Long targetId, Set<String> preferred) {
        var tree = auth.readTree(treeId);
        auth.requireWrite(tree.getClan());
        var plan = plan(tree, sourceId, targetId, preferred);
        var projected = memberMapper.toResponse(memberMapper.toEntity(plan.profile()));
        projected.setId(targetId);
        projected.setFamilyTreeId(treeId);
        projected.setVersion(plan.target().getVersion());
        return new MemberMergePreviewResponse(
                treeId,
                tree.getVersion(),
                profiles.getMemberById(sourceId),
                profiles.getMemberById(targetId),
                projected,
                plan.counts(),
                plan.conflicts(),
                mergeWarnings(plan),
                plan.revoke());
    }

    private List<String> mergeWarnings(Plan plan) {
        var warnings = new ArrayList<>(List.of(
                        "MOST_RESTRICTIVE_VISIBILITY",
                        "SOURCE_ID_RETAINED_ARCHIVED",
                        "DUPLICATE_ASSERTIONS_RETAINED_DISPUTED",
                        "MANUAL_RECOVERY_ONLY"));
        var accepted = plan.projected().stream()
                .filter(e -> e.getStatus() == RelationshipStatus.ACCEPTED).toList();
        for (var edge : accepted) {
            if (RelationshipType.isPartnership(edge.getRelationshipType())) {
                var result = consanguinity.assessRelationships(accepted,
                        edge.getFromMember().getId(), edge.getToMember().getId());
                if (result.prohibited() || result.requiresReview() || result.limitReached()) {
                    warnings.add("PARTNERSHIP_REVIEW:" + edge.getId() + ":"
                            + (result.limitReached() ? "CONSANGUINITY_CHECK_INCOMPLETE" : result.status()));
                }
            }
        }
        return List.copyOf(warnings);
    }

    @Override
    @Transactional
    public MemberMergeResponse merge(Long treeId, MemberMergeRequest request) {
        var tree = auth.lockTreeForWrite(treeId);
        var plan =
                plan(
                        tree,
                        request.getSourceMemberId(),
                        request.getTargetMemberId(),
                        request.getPreferSourceFields());
        if (tree.getVersion() != request.getExpectedTreeVersion()
                || plan.source().getVersion() != request.getExpectedSourceVersion()
                || plan.target().getVersion() != request.getExpectedTargetVersion()) {
            conflict("VERSION_CONFLICT");
        }
        if (!plan.conflicts().isEmpty()) {
            conflict(plan.conflicts().get(0));
        }
        if (plan.revoke() && !request.isRevokeSourceConsent()) {
            conflict("SOURCE_CONSENT_REVOCATION_REQUIRED");
        }
        var source = plan.source();
        var target = plan.target();
        var sourceLinks =
                links.findByMemberIdAndStatus(source.getId(), AccountLinkStatus.CONFIRMED);
        sourceLinks.addAll(
                links.findByMemberIdAndStatus(source.getId(), AccountLinkStatus.PENDING));
        var affectedProposals =
                proposals.findAll(
                        (r, q, cb) ->
                                cb.and(
                                        cb.equal(r.get("familyTree").get("id"), treeId),
                                        cb.equal(r.get("status"), ChangeProposalStatus.PENDING),
                                        cb.or(
                                                cb.equal(
                                                        r.get("subjectMember").get("id"),
                                                        source.getId()),
                                                cb.equal(
                                                        r.get("otherMember").get("id"),
                                                        source.getId()))));
        var before = json.createObjectNode();
        before.set("source", json.valueToTree(profiles.getMemberById(source.getId())));
        before.set("target", json.valueToTree(profiles.getMemberById(target.getId())));
        before.set(
                "relationships",
                json.valueToTree(plan.originals().stream().map(edgeMapper::toResponse).toList()));
        before.set(
                "orders",
                json.valueToTree(
                        plan.orderOriginals().stream()
                                .map(
                                        o ->
                                                Map.of(
                                                        "id",
                                                        o.getId(),
                                                        "parentId",
                                                        o.getParent().getId(),
                                                        "olderId",
                                                        o.getOlderMember().getId(),
                                                        "youngerId",
                                                        o.getYoungerMember().getId(),
                                                        "sourceNote",
                                                        o.getSourceNote(),
                                                        "visibility",
                                                        o.getVisibility().name()))
                                .toList()));
        before.set(
                "evidence",
                json.valueToTree(
                        source.getEvidences().stream()
                                .map(
                                        e -> {
                                            var node = json.createObjectNode();
                                            node.put("id", e.getId());
                                            node.put("memberId", source.getId());
                                            return node;
                                        })
                                .toList()));
        before.set(
                "mediaIds",
                json.valueToTree(source.getMediaAssets().stream().map(m -> m.getId()).toList()));
        before.set(
                "targetMediaIds",
                json.valueToTree(target.getMediaAssets().stream().map(m -> m.getId()).toList()));
        before.set(
                "eventIds",
                json.valueToTree(source.getRelatedEvents().stream().map(e -> e.getId()).toList()));
        before.set(
                "accountLinkIds",
                json.valueToTree(sourceLinks.stream().map(MemberAccountLink::getId).toList()));
        before.set(
                "proposalIds",
                json.valueToTree(affectedProposals.stream().map(ChangeProposal::getId).toList()));
        // Release accepted duplicate keys before rewiring the survivor; statements remain in the
        // same DB transaction.
        for (int i = 0; i < plan.originals().size(); i++) {
            if (plan.originals().get(i).getStatus() == RelationshipStatus.ACCEPTED
                    && plan.projected().get(i).getStatus() != RelationshipStatus.ACCEPTED) {
                plan.originals().get(i).setStatus(RelationshipStatus.DISPUTED);
                plan.originals().get(i).setCanonicalKey(null);
            }
        }
        edges.flush();
        for (int i = 0; i < plan.originals().size(); i++) {
            var original = plan.originals().get(i);
            var projected = plan.projected().get(i);
            if (original.getFromMember().getId().equals(source.getId())
                    || original.getToMember().getId().equals(source.getId())
                    || original.getFromMember().getId().equals(target.getId())
                    || original.getToMember().getId().equals(target.getId())) {
                original.getFromMember().getFamilyTree().setUpdatedAt(LocalDateTime.now());
                original.getToMember().getFamilyTree().setUpdatedAt(LocalDateTime.now());
            }
            if (projected.getFromMember().getId().equals(target.getId())) {
                projected.setFromMember(target);
            }
            if (projected.getToMember().getId().equals(target.getId())) {
                projected.setToMember(target);
            }
            edgeMapper.copy(projected, original);
        }
        var aliasKeys = new HashMap<String, MemberName>();
        target.getNames().forEach(n -> aliasKeys.put(n.getNameType() + ":" + n.getValue(), n));
        for (var name : new ArrayList<>(source.getNames())) {
            var duplicate = aliasKeys.putIfAbsent(name.getNameType() + ":" + name.getValue(), name);
            if (duplicate == null) {
                name.setMember(target);
            } else {
                duplicate.setVisibility(restrict(duplicate.getVisibility(), name.getVisibility()));
                if (name.getSourceNote() != null
                        && !Objects.equals(name.getSourceNote(), duplicate.getSourceNote())) {
                    duplicate.setSourceNote(
                            duplicate.getSourceNote() == null
                                    ? name.getSourceNote()
                                    : duplicate.getSourceNote() + "\n" + name.getSourceNote());
                }
                names.delete(name);
            }
        }
        for (var identity : List.of(source, target)) {
            if (!identity.isUnknownName()
                    && !identity.getFullName().equals(plan.profile().getFullName())
                    && !aliasKeys.containsKey("FORMER:" + identity.getFullName())) {
                var former =
                        names.save(
                                MemberName.builder()
                                        .member(target)
                                        .value(identity.getFullName())
                                        .normalizedValue(
                                                VietnameseNameNormalizer.search(
                                                        identity.getFullName()))
                                        .nameType("FORMER")
                                        .visibility(identity.getVisibility())
                                        .build());
                aliasKeys.put("FORMER:" + identity.getFullName(), former);
            }
        }
        source.getEvidences().forEach(e -> e.setFamilyMember(target));
        source.getRelatedEvents().forEach(e -> e.setRelatedMember(target));
        Set<Long> mediaIds = new HashSet<>();
        target.getMediaAssets().forEach(m -> mediaIds.add(m.getId()));
        source.getMediaAssets()
                .forEach(
                        m -> {
                            if (mediaIds.add(m.getId())) {
                                target.getMediaAssets().add(m);
                            }
                        });
        source.getMediaAssets().clear();
        Map<FamilyGraphSnapshot.Order, SiblingOrderAssertion> uniqueOrders = new LinkedHashMap<>();
        var duplicateOrders = new ArrayList<SiblingOrderAssertion>();
        for (int i = 0; i < plan.orderOriginals().size(); i++) {
            var o = plan.orderOriginals().get(i);
            var duplicate = uniqueOrders.putIfAbsent(plan.orderProjected().get(i), o);
            if (duplicate != null) {
                duplicate.setVisibility(restrict(duplicate.getVisibility(), o.getVisibility()));
                duplicateOrders.add(o);
            }
        }
        orders.deleteAll(duplicateOrders);
        orders.flush();
        uniqueOrders.forEach(
                (projected, o) -> {
                    if (projected.parentId().equals(target.getId())) {
                        o.setParent(target);
                    }
                    if (projected.olderMemberId().equals(target.getId())) {
                        o.setOlderMember(target);
                    }
                    if (projected.youngerMemberId().equals(target.getId())) {
                        o.setYoungerMember(target);
                    }
                });
        for (var l : sourceLinks) {
            l.setStatus(AccountLinkStatus.REVOKED);
            l.setConfirmedMember(null);
            l.setConfirmedUser(null);
            l.setRevokedAt(LocalDateTime.now());
            l.setRevokedBy(caller.caller());
        }
        affectedProposals.forEach(p -> p.setStatus(ChangeProposalStatus.CANCELLED));
        memberMapper.copyProfile(plan.profile(), target);
        target.setUpdatedAt(LocalDateTime.now());
        source.setArchived(true);
        source.setArchivedAt(LocalDateTime.now());
        source.setMergedInto(target);
        source.setUpdatedAt(LocalDateTime.now());
        tree.setUpdatedAt(LocalDateTime.now());
        members.flush();
        var after =
                json.createObjectNode()
                        .put("sourceVersion", source.getVersion())
                        .put("targetVersion", target.getVersion())
                        .put("graphVersion", tree.getVersion());
        var record =
                recoveries.saveAndFlush(
                        MemberMergeRecord.builder()
                                .familyTree(tree)
                                .sourceMember(source)
                                .targetMember(target)
                                .actor(caller.caller())
                                .beforeJson(before.toString())
                                .afterJson(after.toString())
                                .build());
        audit.record(
                tree,
                "MERGE",
                "MEMBER",
                source.getId(),
                request.getExpectedSourceVersion(),
                source.getVersion());
        return new MemberMergeResponse(
                record.getId(),
                source.getId(),
                target.getId(),
                source.getVersion(),
                target.getVersion(),
                tree.getVersion(),
                "MANUAL_RECOVERY_FROM_RESTRICTED_SNAPSHOT");
    }

    @Override
    public JsonNode recovery(Long treeId, Long id) {
        var tree = auth.readTree(treeId);
        auth.requireWrite(tree.getClan());
        var record =
                recoveries
                        .findByIdAndFamilyTreeId(id, treeId)
                        .orElseThrow(() -> new ResourceNotFoundException("MergeRecord", id));
        try {
            return json.createObjectNode()
                    .put("id", id)
                    .put("recoveryMode", "MANUAL_REVIEW_REQUIRED")
                    .set("before", json.readTree(record.getBeforeJson()));
        } catch (Exception ex) {
            throw new GenealogyException(
                    "RECOVERY_UNAVAILABLE",
                    "Recovery snapshot is unavailable",
                    HttpStatus.CONFLICT);
        }
    }

    private boolean validOrders(List<FamilyGraphSnapshot.Order> values) {
        Map<Long, Map<Long, Set<Long>>> groups = new HashMap<>();
        for (var o : values) {
            if (o.olderMemberId().equals(o.youngerMemberId())) {
                return false;
            }
            groups.computeIfAbsent(o.parentId(), k -> new HashMap<>())
                    .computeIfAbsent(o.olderMemberId(), k -> new HashSet<>())
                    .add(o.youngerMemberId());
        }
        for (var edges : groups.values()) {
            Map<Long, Integer> degree = new HashMap<>();
            edges.forEach(
                    (from, to) -> {
                        degree.putIfAbsent(from, 0);
                        to.forEach(id -> degree.merge(id, 1, Integer::sum));
                    });
            var queue = new ArrayDeque<Long>();
            degree.forEach(
                    (id, n) -> {
                        if (n == 0) {
                            queue.add(id);
                        }
                    });
            int visited = 0;
            while (!queue.isEmpty()) {
                Long id = queue.remove();
                visited++;
                for (Long next : edges.getOrDefault(id, Set.of())) {
                    if (degree.merge(next, -1, Integer::sum) == 0) {
                        queue.add(next);
                    }
                }
            }
            if (visited != degree.size()) {
                return false;
            }
        }
        return true;
    }

    private CreateFamilyMemberRequest profile(FamilyMember m) {
        var p = new CreateFamilyMemberRequest();
        p.setFamilyTreeId(m.getFamilyTree().getId());
        p.setFullName(m.getFullName());
        p.setGender(m.getGender());
        p.setBirthDate(m.getBirthDate());
        p.setDeathDate(m.getDeathDate());
        p.setDeathAnniversary(m.getDeathAnniversary());
        p.setDateOfBirth(m.getDateOfBirth());
        p.setDateOfDeath(m.getDateOfDeath());
        p.setLifeStatus(m.getLifeStatus());
        p.setVisibility(m.getVisibility());
        p.setUnknownName(m.isUnknownName());
        p.setBiography(m.getBiography());
        p.setHometown(m.getHometown());
        p.setAvatarUrl(m.getAvatarUrl());
        p.setGenerationLevel(m.getGenerationLevel());
        return p;
    }

    private Long replace(Long id, Long source, Long target) {
        return id.equals(source) ? target : id;
    }

    private GenealogyVisibility restrict(GenealogyVisibility a, GenealogyVisibility b) {
        return a != GenealogyVisibility.MEMBERS_ONLY || b != GenealogyVisibility.MEMBERS_ONLY
                ? GenealogyVisibility.RESTRICTED
                : GenealogyVisibility.MEMBERS_ONLY;
    }

    private void conflict(String code) {
        throw new GenealogyException(
                code,
                "Member lifecycle operation conflicts with current data",
                HttpStatus.CONFLICT);
    }

    private record Plan(
            FamilyMember source,
            FamilyMember target,
            CreateFamilyMemberRequest profile,
            List<FamilyRelationship> originals,
            List<FamilyRelationship> projected,
            List<SiblingOrderAssertion> orderOriginals,
            List<FamilyGraphSnapshot.Order> orderProjected,
            Map<String, Long> counts,
            List<String> conflicts,
            boolean revoke) {}
}
