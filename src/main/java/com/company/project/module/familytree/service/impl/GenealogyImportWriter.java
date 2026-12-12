package com.company.project.module.familytree.service.impl;

import com.company.project.module.familytree.entity.FamilyBranch;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.GenealogyImport;
import com.company.project.module.familytree.entity.GenealogyImportMapping;
import com.company.project.module.familytree.entity.MemberName;
import com.company.project.module.familytree.entity.RelationshipEvidence;
import com.company.project.module.familytree.entity.SiblingOrderAssertion;
import com.company.project.module.familytree.entity.SourceEvidence;
import com.company.project.module.familytree.enums.BranchStatus;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.repository.FamilyBranchRepository;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import com.company.project.module.familytree.repository.GenealogyImportMappingRepository;
import com.company.project.module.familytree.repository.MemberNameRepository;
import com.company.project.module.familytree.repository.RelationshipEvidenceRepository;
import com.company.project.module.familytree.repository.SiblingOrderAssertionRepository;
import com.company.project.module.familytree.repository.SourceEvidenceRepository;
import com.company.project.module.familytree.service.FamilyRelationshipInvariantService;
import com.company.project.module.familytree.support.GenealogyImportAccess;
import com.company.project.module.familytree.support.GenealogyImportProfiles;
import com.company.project.module.familytree.support.GenealogyAudit;
import com.company.project.module.familytree.support.VietnameseNameNormalizer;
import com.company.project.module.user.entity.User;

import jakarta.persistence.EntityManager;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
class GenealogyImportWriter {
    private final GenealogyImportAccess access;
    private final GenealogyImportProfiles profiles;
    private final GenealogyImportPlanning planning;
    private final FamilyRelationshipInvariantService invariants;
    private final FamilyMemberRepository members;
    private final FamilyRelationshipRepository edges;
    private final FamilyBranchRepository branches;
    private final MemberNameRepository names;
    private final SourceEvidenceRepository evidence;
    private final RelationshipEvidenceRepository evidenceLinks;
    private final SiblingOrderAssertionRepository orders;
    private final GenealogyImportMappingRepository mappings;
    private final EntityManager em;
    private final GenealogyAudit audit;

    Map<String, Object> execute(GenealogyImport r, GenealogyImportPlanning.Build build) {
        var targetTree = access.tree(r.getTargetTreeId());
        Map<Long, FamilyMember> actual = new LinkedHashMap<>();
        Map<Long, FamilyMember> temporary = new HashMap<>();
        Map<Long, FamilyMember> bySource = new HashMap<>();
        for (var source : build.scope().people()) {
            var planned = build.people().get(source.getId());
            Long temporaryId = planned.getId();
            FamilyMember row =
                    temporaryId < 0
                            ? new FamilyMember()
                            : members.findById(temporaryId).orElseThrow();
            row.setFamilyTree(targetTree);
            profiles.apply(row, build.profiles().get(source.getId()));
            row.setUpdatedAt(LocalDateTime.now());
            row = members.saveAndFlush(row);
            actual.put(row.getId(), row);
            temporary.put(temporaryId, row);
            bySource.put(source.getId(), row);
            var choice =
                    build.plan().members().stream()
                            .filter(c -> c.sourceId().equals(source.getId()))
                            .findFirst()
                            .orElseThrow();
            if (temporaryId < 0
                    || choice.fields() != null
                            && choice.fields().get("names") != null
                            && "SOURCE".equals(choice.fields().get("names").take())) {
                var wanted = build.profiles().get(source.getId()).getNames();
                var old = names.findByMemberId(row.getId());
                for (var alias : old) {
                    if (wanted.stream()
                            .noneMatch(
                                    a ->
                                            a.getValue().equals(alias.getValue())
                                                    && a.getNameType()
                                                            .equals(alias.getNameType()))) {
                        names.delete(alias);
                    }
                }
                for (var alias : wanted) {
                    var n =
                            old.stream()
                                    .filter(
                                            a ->
                                                    a.getValue().equals(alias.getValue())
                                                            && a.getNameType()
                                                                    .equals(alias.getNameType()))
                                    .findFirst()
                                    .orElseGet(MemberName::new);
                    n.setMember(row);
                    n.setValue(alias.getValue());
                    n.setNormalizedValue(VietnameseNameNormalizer.search(alias.getValue()));
                    n.setNameType(alias.getNameType());
                    n.setSourceNote(alias.getSourceNote());
                    n.setVisibility(alias.getVisibility());
                    names.save(n);
                }
            }
            map(r, "MEMBER", source.getId(), row.getId(), source.getVersion(), choice);
            if (GenealogyImportProfiles.fields(planning.read(r.getSourceDisclosureJson()))
                    .contains("names")) {
                for (var original : names.findByMemberId(source.getId())) {
                    var copied =
                            names.findByMemberId(row.getId()).stream()
                                    .filter(
                                            n ->
                                                    n.getValue().equals(original.getValue())
                                                            && n.getNameType()
                                                                    .equals(original.getNameType()))
                                    .findFirst();
                    if (copied.isPresent()) {
                        map(
                                r,
                                "NAME",
                                original.getId(),
                                copied.get().getId(),
                                0,
                                Map.of("sourceUpdatedAt", original.getUpdatedAt()));
                    }
                }
            }
        }
        Map<FamilyRelationship, FamilyRelationship> saved = new IdentityHashMap<>();
        Map<Long, FamilyRelationship> sourceEdges = new HashMap<>();
        for (var relation : build.relations()) {
            FamilyRelationship row;
            if (relation.reuseId() != null) {
                row = edges.findById(relation.reuseId()).orElseThrow();
            } else if (saved.containsKey(relation.edge())) {
                row = saved.get(relation.edge());
            } else {
                var e = relation.edge();
                e.setFromMember(
                        temporary.getOrDefault(e.getFromMember().getId(), e.getFromMember()));
                e.setToMember(temporary.getOrDefault(e.getToMember().getId(), e.getToMember()));
                planning.normalize(e);
                e.setFamilyTree(e.getFromMember().getFamilyTree());
                e.setVisibility(GenealogyVisibility.valueOf(build.plan().visibility()));
                e.setId(null);
                e.setVersion(0);
                invariants.validate(e);
                row = edges.saveAndFlush(e);
                if (row.getHistoricalRecordReason() != null) {
                    audit.record(row.getFamilyTree(), "ATTEST_HISTORY", "RELATIONSHIP",
                            row.getId(), null, row.getVersion());
                }
                saved.put(relation.edge(), row);
            }
            if (relation.sourceId() != null) {
                var original = em.find(FamilyRelationship.class, relation.sourceId());
                sourceEdges.put(relation.sourceId(), row);
                map(
                        r,
                        "RELATIONSHIP",
                        relation.sourceId(),
                        row.getId(),
                        original.getVersion(),
                        Map.of("sourceTreeId", r.getSourceTreeId()));
            }
        }
        Map<Long, SourceEvidence> copiedEvidence = new HashMap<>();
        for (var source : build.evidence().values()) {
            if (!bySource.containsKey(source.getFamilyMember().getId())) {
                continue;
            }
            SourceEvidence copy =
                    SourceEvidence.builder()
                            .familyMember(bySource.get(source.getFamilyMember().getId()))
                            .title(source.getTitle())
                            .description(source.getDescription())
                            .sourceType(source.getSourceType())
                            .sourceUrl(source.getSourceUrl())
                            .visibility(GenealogyVisibility.RESTRICTED)
                            .providedBy(em.getReference(User.class, r.getTargetOwnerId()))
                            .build();
            copy = evidence.saveAndFlush(copy);
            copiedEvidence.put(source.getId(), copy);
            map(
                    r,
                    "EVIDENCE",
                    source.getId(),
                    copy.getId(),
                    source.getVersion(),
                    Map.of(
                            "filePolicy",
                            "KEEP_SOURCE",
                            "providerSourceId",
                            source.getProvidedBy() == null ? 0 : source.getProvidedBy().getId()));
        }
        if (!sourceEdges.isEmpty()) {
            var links =
                    em.createQuery(
                                    "select l from RelationshipEvidence l where l.relationship.id"
                                            + " in :ids",
                                    RelationshipEvidence.class)
                            .setParameter("ids", sourceEdges.keySet())
                            .getResultList();
            for (var link : links) {
                if (copiedEvidence.containsKey(link.getEvidence().getId())) {
                    attach(
                            sourceEdges.get(link.getRelationship().getId()),
                            copiedEvidence.get(link.getEvidence().getId()));
                }
            }
        }
        if (build.plan().connection() != null
                && "PARENT_CHILD".equals(build.plan().connection().type())) {
            var connection =
                    build.relations().stream()
                            .filter(e -> e.sourceId() == null)
                            .findFirst()
                            .orElseThrow();
            var edge =
                    connection.reuseId() != null
                            ? edges.findById(connection.reuseId()).orElseThrow()
                            : saved.get(connection.edge());
            for (Long id : build.plan().connection().evidenceIds()) {
                SourceEvidence proof = copiedEvidence.getOrDefault(id, build.evidence().get(id));
                if (proof.getFamilyMember().getFamilyTree().getId().equals(r.getTargetTreeId())) {
                    attach(edge, proof);
                }
            }
        }
        Map<Long, FamilyBranch> branchMap = new HashMap<>();
        FamilyBranch rootBranch = null;
        List<GenealogyImportPlanning.BranchPlan> pending = new ArrayList<>(build.branches());
        while (!pending.isEmpty()) {
            int before = pending.size();
            for (var p : new ArrayList<>(pending)) {
                if (p.parentSourceId() != null && !branchMap.containsKey(p.parentSourceId())) {
                    continue;
                }
                FamilyBranch branch =
                        p.reuseId() == null
                                ? new FamilyBranch()
                                : branches.findById(p.reuseId()).orElseThrow();
                if (p.reuseId() == null) {
                    branch.setTree(targetTree);
                    branch.setName(p.name());
                    branch.setStatus(p.status());
                    branch.setRootMember(
                            p.root() == null
                                    ? null
                                    : temporary.getOrDefault(p.root().getId(), p.root()));
                    branch.setParentBranch(
                            p.parentTargetId() != null
                                    ? branches.findById(p.parentTargetId()).orElseThrow()
                                    : p.parentSourceId() != null
                                            ? branchMap.get(p.parentSourceId())
                                            : null);
                    branch = branches.saveAndFlush(branch);
                }
                if (rootBranch == null) {
                    rootBranch = branch;
                }
                if (p.sourceId() != null) {
                    branchMap.put(p.sourceId(), branch);
                    var original = em.find(FamilyBranch.class, p.sourceId());
                    map(
                            r,
                            "BRANCH",
                            p.sourceId(),
                            branch.getId(),
                            original.getVersion(),
                            Map.of("sourceName", original.getName()));
                }
                pending.remove(p);
            }
            if (pending.size() == before) {
                GenealogyImportAccess.conflict("IMPORT_BRANCH_HIERARCHY_UNRESOLVED");
            }
        }
        for (var order : build.orders()) {
            FamilyMember parent = bySource.get(order.getParent().getId()),
                    older = bySource.get(order.getOlderMember().getId()),
                    younger = bySource.get(order.getYoungerMember().getId());
            var existing =
                    em.createQuery(
                                    "select o from SiblingOrderAssertion o where o.parent.id=:p and"
                                            + " o.olderMember.id=:a and o.youngerMember.id=:b",
                                    SiblingOrderAssertion.class)
                            .setParameter("p", parent.getId())
                            .setParameter("a", older.getId())
                            .setParameter("b", younger.getId())
                            .getResultList();
            var copy =
                    existing.isEmpty()
                            ? orders.saveAndFlush(
                                    SiblingOrderAssertion.builder()
                                            .parent(parent)
                                            .olderMember(older)
                                            .youngerMember(younger)
                                            .sourceNote(
                                                    "Genealogy import "
                                                            + r.getId()
                                                            + ", order "
                                                            + order.getId())
                                            .visibility(GenealogyVisibility.RESTRICTED)
                                            .build())
                            : existing.get(0);
            map(
                    r,
                    "ORDER",
                    order.getId(),
                    copy.getId(),
                    order.getVersion(),
                    Map.of("sourceTreeId", r.getSourceTreeId()));
        }
        invariants.validateAll(
                edges.findByFamilyTreeClanIdAndStatus(
                        r.getTargetClanId(), RelationshipStatus.ACCEPTED));
        for (var source : build.scope().people()) {
            source.setArchived(true);
            source.setArchivedAt(LocalDateTime.now());
            source.setImportedToTreeId(r.getTargetTreeId());
        }
        List<FamilyBranch> historyBranches = new ArrayList<>(build.scope().branches());
        while (!historyBranches.isEmpty()) {
            var leaves =
                    historyBranches.stream()
                            .filter(
                                    parent ->
                                            historyBranches.stream()
                                                    .noneMatch(
                                                            child ->
                                                                    child.getParentBranch() != null
                                                                            && child.getParentBranch()
                                                                                    .getId()
                                                                                    .equals(
                                                                                            parent
                                                                                                    .getId())))
                            .toList();
            if (leaves.isEmpty()) {
                GenealogyImportAccess.conflict("IMPORT_BRANCH_HIERARCHY_UNRESOLVED");
            }
            for (var leaf : leaves) {
                leaf.setStatus(BranchStatus.ARCHIVED);
                branches.flush();
                historyBranches.remove(leaf);
            }
        }
        access.tree(r.getSourceTreeId()).setUpdatedAt(LocalDateTime.now());
        targetTree.setUpdatedAt(LocalDateTime.now());
        em.flush();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("targetTreeId", r.getTargetTreeId());
        result.put("branchId", Objects.requireNonNull(rootBranch).getId());
        result.put("newPeople", build.preview().newPeople());
        result.put("reusedPeople", build.preview().reusedPeople());
        result.put(
                "mappings",
                mappings.findByImportIdOrderById(r.getId()).stream()
                        .map(
                                m ->
                                        Map.of(
                                                "kind",
                                                m.getKind(),
                                                "sourceId",
                                                m.getSourceId(),
                                                "targetId",
                                                m.getTargetId(),
                                                "sourceVersion",
                                                m.getSourceVersion()))
                        .toList());
        return result;
    }

    private void attach(FamilyRelationship edge, SourceEvidence proof) {
        Long count =
                em.createQuery(
                                "select count(l) from RelationshipEvidence l where"
                                        + " l.relationship.id=:r and l.evidence.id=:e",
                                Long.class)
                        .setParameter("r", edge.getId())
                        .setParameter("e", proof.getId())
                        .getSingleResult();
        if (count == 0) {
            evidenceLinks.saveAndFlush(
                    RelationshipEvidence.builder().relationship(edge).evidence(proof).build());
        }
    }

    private void map(
            GenealogyImport r,
            String kind,
            Long source,
            Long target,
            long version,
            Object provenance) {
        var row = new GenealogyImportMapping();
        row.setImportId(r.getId());
        row.setKind(kind);
        row.setSourceId(source);
        row.setTargetId(target);
        row.setSourceVersion(version);
        row.setProvenanceJson(planning.write(provenance));
        mappings.saveAndFlush(row);
    }
}
