package com.company.project.module.familytree.service.impl;

import com.company.project.common.response.PageResponse;
import com.company.project.module.audit.model.AuditEntry;
import com.company.project.module.audit.service.AuditLogService;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.familytree.dto.request.GenealogyImportCommands;
import com.company.project.module.familytree.dto.response.GenealogyImportPreviewResponse;
import com.company.project.module.familytree.dto.response.GenealogyImportResponse;
import com.company.project.module.familytree.dto.response.GenealogyImportStatusResponse;
import com.company.project.module.familytree.entity.GenealogyImport;
import com.company.project.module.familytree.entity.SourceEvidence;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.familytree.repository.GenealogyImportRepository;
import com.company.project.module.familytree.repository.SourceEvidenceRepository;
import com.company.project.module.familytree.service.GenealogyImportService;
import com.company.project.module.familytree.support.GenealogyImportAccess;
import com.company.project.module.familytree.support.GenealogyImportDiagram;
import com.company.project.module.familytree.support.GenealogyImportInventory;
import com.company.project.module.familytree.support.GenealogyImportProfiles;
import com.company.project.module.familytree.validator.GenealogyImportInput;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import jakarta.persistence.EntityManager;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Transactional
class GenealogyImportServiceImpl implements GenealogyImportService {
    private final GenealogyImportAccess access;
    private final GenealogyImportInventory inventory;
    private final GenealogyImportPlanning planning;
    private final GenealogyImportDrafts drafts;
    private final GenealogyImportWriter writer;
    private final GenealogyImportRepository imports;
    private final SourceEvidenceRepository evidence;
    private final FamilyMemberRepository members;
    private final GenealogyImportProfiles profiles;
    private final ClanAuthorization caller;
    private final AuditLogService audit;
    private final ObjectMapper json;
    private final EntityManager em;

    @Override
    public GenealogyImportResponse create(GenealogyImportCommands.Create c) {
        Long sourceClan =
                members.findTreeClanId(c.sourceTreeId()).orElseThrow(GenealogyImportInput::invalid);
        if (sourceClan.equals(c.targetClanId())) {
            GenealogyImportAccess.conflict("CROSS_CLAN_IMPORT_REQUIRED");
        }
        access.lock(sourceClan, c.targetClanId());
        var source = access.clan(sourceClan);
        var target = access.clan(c.targetClanId());
        caller.requireOwner(source);
        if (target.getOwner() == null) {
            GenealogyImportAccess.conflict("TARGET_OWNER_REQUIRED");
        }
        if (c.sourceBranchId() != null
                && inventory.branches(c.sourceTreeId()).stream()
                        .noneMatch(b -> b.getId().equals(c.sourceBranchId()))) {
            throw GenealogyImportInput.invalid();
        }
        var r = new GenealogyImport();
        r.setSourceClanId(sourceClan);
        r.setSourceTreeId(c.sourceTreeId());
        r.setSourceBranchId(c.sourceBranchId());
        r.setTargetClanId(c.targetClanId());
        r.setSourceOwnerId(source.getOwner().getId());
        r.setTargetOwnerId(target.getOwner().getId());
        r.setSourceOwnerEpoch(source.getOwnershipVersion());
        r.setTargetOwnerEpoch(target.getOwnershipVersion());
        r.setStatus("INVITED");
        var disclosure =
                new GenealogyImportCommands.Disclosure(
                        0,
                        "SOURCE",
                        null,
                        c.fields(),
                        List.of(),
                        c.evidenceIds(),
                        c.excludedMemberIds());
        r.setSourceDisclosureJson(planning.write(disclosure));
        validateDisclosure(r, disclosure);
        r.setSourceDisclosureJson(sealSourceDisclosure(r, disclosure));
        imports.saveAndFlush(r);
        changed(r, "INVITE");
        return response(r);
    }

    @Override
    public GenealogyImportResponse get(Long id) {
        return response(access.request(id, true));
    }

    @Override
    @Transactional(readOnly = true)
    public GenealogyImportStatusResponse status(Long id) {
        var request = access.request(id, true);
        return new GenealogyImportStatusResponse(
                request.getId(), request.getVersion(), request.getStatus());
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<GenealogyImportResponse> list(Long clanId, Pageable pageable) {
        caller.caller();
        caller.requireOwner(access.clan(clanId));
        return PageResponse.from(
                imports.findForClan(clanId, pageable).map(r -> response(r, false)));
    }

    @Override
    public GenealogyImportResponse accept(Long id, long version) {
        var r = access.request(id, true);
        access.side(r, "TARGET");
        access.mutable(r, version);
        if (!"INVITED".equals(r.getStatus())) {
            GenealogyImportAccess.conflict("IMPORT_ALREADY_ACCEPTED");
        }
        r.setStatus("REVIEW");
        reset(r);
        changed(r, "ACCEPT");
        return response(r);
    }

    @Override
    public GenealogyImportResponse disclose(Long id, GenealogyImportCommands.Disclosure c) {
        var r = access.request(id, true);
        access.side(r, c.side());
        access.mutable(r, c.expectedVersion());
        validateDisclosure(r, c);
        if ("SOURCE".equals(c.side())) {
            r.setSourceDisclosureJson(sealSourceDisclosure(r, c));
            r.setTargetDisclosureJson(null);
            r.setTargetTreeId(null);
        } else {
            r.setTargetTreeId(c.targetTreeId());
            r.setTargetDisclosureJson(planning.write(c));
        }
        r.setPlanJson(null);
        reset(r);
        changed(r, "DISCLOSURE");
        return response(r);
    }

    private void validateDisclosure(GenealogyImport r, GenealogyImportCommands.Disclosure c) {
        if (c.fields() == null
                || !GenealogyImportInput.PROFILE_FIELDS.containsAll(c.fields())
                || !c.fields().contains("fullName")) {
            throw GenealogyImportInput.invalid();
        }
        Set<Long> ids;
        if ("SOURCE".equals(c.side())) {
            if (c.targetTreeId() != null || c.memberIds() != null && !c.memberIds().isEmpty()) {
                throw GenealogyImportInput.invalid();
            }
            ids = inventory.scope(r, json.valueToTree(c)).ids();
        } else {
            if (c.targetTreeId() == null
                    || !access.tree(c.targetTreeId()).getClan().getId().equals(r.getTargetClanId())
                    || c.excludedMemberIds() != null && !c.excludedMemberIds().isEmpty()) {
                throw GenealogyImportInput.invalid();
            }
            ids = Set.copyOf(c.memberIds() == null ? List.of() : c.memberIds());
            var available =
                    inventory.members(c.targetTreeId()).stream().map(m -> m.getId()).toList();
            if (!available.containsAll(ids)) {
                throw GenealogyImportInput.invalid();
            }
        }
        for (Long eid : c.evidenceIds() == null ? List.<Long>of() : c.evidenceIds()) {
            SourceEvidence e = evidence.findById(eid).orElseThrow(GenealogyImportInput::invalid);
            if (!ids.contains(e.getFamilyMember().getId())) {
                throw GenealogyImportInput.invalid();
            }
        }
    }

    private String sealSourceDisclosure(GenealogyImport r, GenealogyImportCommands.Disclosure c) {
        var document = json.valueToTree(c);
        var scope = inventory.scope(r, document);
        var grant = (ObjectNode) document;
        grant.set("scopeMemberIds", json.valueToTree(scope.ids().stream().sorted().toList()));
        grant.set(
                "scopeRelationshipIds",
                json.valueToTree(scope.internal().stream().map(e -> e.getId()).sorted().toList()));
        grant.set(
                "scopeBranchIds",
                json.valueToTree(scope.branches().stream().map(e -> e.getId()).sorted().toList()));
        return planning.write(grant);
    }

    @Override
    public GenealogyImportResponse plan(Long id, GenealogyImportCommands.Plan c) {
        if (c.review() != null) {
            throw GenealogyImportInput.invalid();
        }
        var r = access.request(id, true);
        access.side(r, "TARGET");
        access.mutable(r, c.expectedVersion());
        if (!"REVIEW".equals(r.getStatus())) {
            GenealogyImportAccess.conflict("INVITATION_NOT_ACCEPTED");
        }
        r.setPlanJson(planning.write(c));
        reset(r);
        changed(r, "PLAN");
        return response(r);
    }

    @Override
    public GenealogyImportResponse draft(Long id, GenealogyImportCommands.Draft c) {
        var r = access.request(id, true);
        access.side(r, "TARGET");
        access.mutable(r, c.expectedVersion());
        if (!"REVIEW".equals(r.getStatus())) {
            GenealogyImportAccess.conflict("INVITATION_NOT_ACCEPTED");
        }
        r.setPlanJson(planning.write(drafts.create(r, c)));
        reset(r);
        changed(r, "DRAFT");
        return response(r);
    }

    @Override
    public GenealogyImportPreviewResponse preview(Long id, long version) {
        var r = access.request(id, true);
        access.mutable(r, version);
        var build = planning.build(r);
        if (!Objects.equals(r.getPreviewHash(), build.preview().hash())) {
            reset(r);
            r.setPreviewHash(build.preview().hash());
            changed(r, "PREVIEW");
        }
        return versioned(build.preview(), r.getVersion());
    }

    private GenealogyImportPreviewResponse versioned(
            GenealogyImportPreviewResponse p, long version) {
        return new GenealogyImportPreviewResponse(
                p.importId(),
                version,
                p.hash(),
                p.executable(),
                p.sourcePeople(),
                p.newPeople(),
                p.reusedPeople(),
                p.relationships(),
                p.branches(),
                p.evidence(),
                p.targetPeople(),
                p.memberLimit(),
                p.blockers(),
                p.comparison(),
                p.projection(),
                p.dependencies());
    }

    @Override
    public JsonNode candidates(Long id) {
        var r = access.request(id, true);
        access.side(r, "TARGET");
        if (!access.current(r) || r.getTargetTreeId() == null || !"REVIEW".equals(r.getStatus())) {
            GenealogyImportAccess.conflict("TARGET_DISCLOSURE_REQUIRED");
        }
        return json.valueToTree(
                planning.candidates(
                        inventory.scope(r, planning.read(r.getSourceDisclosureJson())),
                        inventory.members(r.getTargetTreeId())));
    }

    @Override
    public GenealogyImportResponse confirm(Long id, GenealogyImportCommands.Command c) {
        var r = access.request(id, true);
        access.side(r, c.side());
        // Each owner may confirm the same preview concurrently. The hash below
        // identifies the reviewed data even if the other confirmation advanced the version.
        if (c.expectedVersion() > r.getVersion()) {
            GenealogyImportAccess.conflict("VERSION_CONFLICT");
        }
        access.mutable(r, r.getVersion());
        var build = planning.build(r);
        validPreview(r, c.previewHash(), build);
        if ("SOURCE".equals(c.side())) {
            if (Objects.equals(r.getSourceConfirmation(), c.previewHash())) {
                return response(r);
            }
            r.setSourceConfirmation(c.previewHash());
        } else {
            if (Objects.equals(r.getTargetConfirmation(), c.previewHash())) {
                return response(r);
            }
            r.setTargetConfirmation(c.previewHash());
        }
        changed(r, "CONFIRM_" + c.side());
        return response(r);
    }

    @Override
    public GenealogyImportResponse execute(Long id, GenealogyImportCommands.Command c) {
        var r = access.request(id, true);
        access.side(r, "TARGET");
        if ("COMPLETED".equals(r.getStatus())) {
            return response(r);
        }
        access.mutable(r, c.expectedVersion());
        var build = planning.build(r);
        validPreview(r, c.previewHash(), build);
        if (!Objects.equals(r.getSourceConfirmation(), c.previewHash())
                || !Objects.equals(r.getTargetConfirmation(), c.previewHash())) {
            GenealogyImportAccess.conflict("BOTH_OWNERS_MUST_CONFIRM");
        }
        r.setResultJson(planning.write(writer.execute(r, build)));
        r.setStatus("COMPLETED");
        changed(r, "EXECUTE");
        return response(r);
    }

    private void validPreview(GenealogyImport r, String hash, GenealogyImportPlanning.Build build) {
        if (hash == null
                || !hash.equals(r.getPreviewHash())
                || !hash.equals(build.preview().hash())) {
            GenealogyImportAccess.conflict("IMPORT_PREVIEW_STALE");
        }
        if (!build.preview().executable()) {
            GenealogyImportAccess.conflict("IMPORT_PREVIEW_BLOCKED");
        }
    }

    @Override
    public GenealogyImportResponse cancel(Long id, GenealogyImportCommands.Command c) {
        var r = access.request(id, true);
        if (r.getVersion() != c.expectedVersion()) {
            GenealogyImportAccess.conflict("VERSION_CONFLICT");
        }
        if (!List.of("INVITED", "REVIEW").contains(r.getStatus())) {
            GenealogyImportAccess.conflict("IMPORT_TERMINAL");
        }
        r.setStatus("CANCELLED");
        reset(r);
        changed(r, "CANCEL");
        return response(r);
    }

    private void reset(GenealogyImport r) {
        r.setPreviewHash(null);
        r.setSourceConfirmation(null);
        r.setTargetConfirmation(null);
    }

    private void changed(GenealogyImport r, String action) {
        r.setUpdatedAt(LocalDateTime.now());
        imports.flush();
        audit.append(
                new AuditEntry(
                        caller.callerId(),
                        "GENEALOGY_IMPORT_" + action,
                        "GENEALOGY_IMPORT",
                        r.getId(),
                        Map.of(
                                "version",
                                r.getVersion(),
                                "sourceClanId",
                                r.getSourceClanId(),
                                "targetClanId",
                                r.getTargetClanId())));
    }

    private GenealogyImportResponse response(GenealogyImport r) {
        return response(r, true);
    }

    private GenealogyImportResponse response(GenealogyImport r, boolean details) {
        boolean current = access.current(r), complete = "COMPLETED".equals(r.getStatus());
        boolean shared = details && current && !complete && !"CANCELLED".equals(r.getStatus());
        var manifest = json.createObjectNode();
        boolean valid = complete && r.getPreviewHash() != null;
        if (shared) {
            manifest.set("sourceDisclosure", planning.read(r.getSourceDisclosureJson()));
            manifest.set("targetDisclosure", planning.read(r.getTargetDisclosureJson()));
            var scope = inventory.scope(r, planning.read(r.getSourceDisclosureJson()));
            manifest.set(
                    "sourcePeople",
                    json.valueToTree(
                            scope.people().stream()
                                    .map(
                                            m ->
                                                    profiles.disclosed(
                                                            m,
                                                            GenealogyImportProfiles.fields(
                                                                    planning.read(
                                                                            r
                                                                                    .getSourceDisclosureJson()))))
                                    .toList()));
            manifest.set(
                    "sourceRelationshipIds",
                    json.valueToTree(scope.internal().stream().map(e -> e.getId()).toList()));
            manifest.set(
                    "sourceBranchIds",
                    json.valueToTree(scope.branches().stream().map(b -> b.getId()).toList()));
            manifest.put("boundaryRelationships", scope.boundary().size());
            JsonNode target = planning.read(r.getTargetDisclosureJson());
            Set<Long> ids = GenealogyImportInventory.ids(target.path("memberIds"));
            manifest.set(
                    "targetPeople",
                    json.valueToTree(
                            r.getTargetTreeId() == null
                                    ? List.of()
                                    : inventory.members(r.getTargetTreeId()).stream()
                                            .filter(m -> ids.contains(m.getId()))
                                            .map(
                                                    m ->
                                                            profiles.disclosed(
                                                                    m,
                                                                    GenealogyImportProfiles.fields(
                                                                            target)))
                                            .toList()));
            manifest.set("sourceEdges", json.valueToTree(
                    GenealogyImportDiagram.edges(scope.internal(), manifest.path("sourcePeople"))));
            manifest.set("targetEdges", json.valueToTree(
                    GenealogyImportDiagram.edges(
                            r.getTargetTreeId() == null ? List.of() : inventory.relationships(r.getTargetClanId()),
                            manifest.path("targetPeople"))));
            if (r.getPreviewHash() != null) {
                valid = r.getPreviewHash().equals(planning.build(r).preview().hash());
            }
        }
        return new GenealogyImportResponse(
                r.getId(),
                r.getVersion(),
                r.getStatus(),
                r.getSourceClanId(),
                r.getTargetClanId(),
                r.getSourceTreeId(),
                r.getTargetTreeId(),
                current,
                valid && Objects.equals(r.getPreviewHash(), r.getSourceConfirmation()),
                valid && Objects.equals(r.getPreviewHash(), r.getTargetConfirmation()),
                valid || complete ? r.getPreviewHash() : null,
                shared ? manifest : null,
                shared ? planning.read(r.getPlanJson()) : null,
                complete && details ? planning.read(r.getResultJson()) : null);
    }
}
