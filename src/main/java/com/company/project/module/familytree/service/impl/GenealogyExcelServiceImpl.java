package com.company.project.module.familytree.service.impl;

import com.company.project.common.exception.BadRequestException;
import com.company.project.common.time.BusinessTime;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.familytree.dto.request.CreateFamilyMemberRequest;
import com.company.project.module.familytree.dto.request.CreateFamilyRelationshipRequest;
import com.company.project.module.familytree.dto.response.GenealogyExcelResponse;
import com.company.project.module.familytree.entity.*;
import com.company.project.module.familytree.enums.*;
import com.company.project.module.familytree.exception.GenealogyException;
import com.company.project.module.familytree.repository.*;
import com.company.project.module.familytree.service.*;
import com.company.project.module.familytree.support.*;
import com.company.project.module.familytree.validator.RelationshipRequestValidator;
import com.company.project.module.subscription.service.SubscriptionEntitlementService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
class GenealogyExcelServiceImpl implements GenealogyExcelService {
    private final FamilyTreeAuthorization authorization;
    private final ClanAuthorization caller;
    private final GenealogyExcelWorkbook workbook;
    private final GenealogyImportProfiles profiles;
    private final FamilyMemberRepository members;
    private final FamilyRelationshipRepository relationships;
    private final FamilyMemberService memberService;
    private final FamilyRelationshipInvariantService invariants;
    private final RelationshipRequestValidator relationshipValidator;
    private final SubscriptionEntitlementService entitlements;
    private final GenealogyExcelImportRepository imports;
    private final GenealogyAudit audit;
    private final ObjectMapper json;
    private final EntityManager em;

    private record Plan(Map<String, CreateFamilyMemberRequest> people, List<FamilyRelationship> edges,
            Map<Long, String> keys, String fileHash, String previewHash) {}

    @Override
    public GenealogyExcelResponse.File template(Long treeId) {
        readOwner(treeId);
        return file("vietlineage-template.xlsx", workbook.write(Map.of(), List.of()));
    }

    @Override
    public GenealogyExcelResponse.File export(Long treeId) {
        readOwner(treeId);
        var visible = members.findAll((root, query, cb) -> cb.and(
                cb.equal(root.get("familyTree").get("id"), treeId),
                cb.isFalse(root.get("archived")), cb.isFalse(root.get("erasurePending")),
                cb.isFalse(root.get("directIdentifiersRemoved")), cb.isNull(root.get("mergedInto")),
                cb.isNull(root.get("importedToTreeId"))),
                PageRequest.of(0, GenealogyExcelWorkbook.MAX_MEMBERS + 1, Sort.by("id")));
        if (visible.getTotalElements() > GenealogyExcelWorkbook.MAX_MEMBERS) throw invalid("Tree exceeds workbook member limit");
        Map<String, ObjectNode> people = new LinkedHashMap<>();
        Set<Long> ids = new HashSet<>();
        for (var m : visible) {
            ids.add(m.getId());
            ObjectNode profile = profiles.profile(m);
            // Never export account links or signed/external avatar URLs.
            profile.remove(List.of("userId", "familyTreeId", "avatarUrl"));
            people.put("M" + m.getId(), profile);
        }
        List<GenealogyExcelWorkbook.RelationRow> edges = new ArrayList<>();
        if (!ids.isEmpty()) {
            var page = relationships.findAll((root, query, cb) -> cb.and(
                    cb.equal(root.get("familyTree").get("id"), treeId),
                    root.get("fromMember").get("id").in(ids), root.get("toMember").get("id").in(ids)),
                    PageRequest.of(0, GenealogyExcelWorkbook.MAX_EDGES + 1, Sort.by("id")));
            if (page.getTotalElements() > GenealogyExcelWorkbook.MAX_EDGES) throw invalid("Tree exceeds workbook relationship limit");
            for (var edge : page) {
                ObjectNode facts = json.createObjectNode();
                facts.put("relationshipType", edge.getRelationshipType().name());
                put(facts, "parentageKind", edge.getParentageKind());
                put(facts, "parentRole", edge.getParentRole());
                put(facts, "status", edge.getStatus());
                put(facts, "visibility", edge.getVisibility());
                put(facts, "partnershipState", edge.getPartnershipState());
                put(facts, "episode", edge.getEpisode());
                put(facts, "validFrom", edge.getValidFrom());
                put(facts, "validUntil", edge.getValidUntil());
                put(facts, "sourceNote", edge.getSourceNote());
                put(facts, "historicalRecordReason", edge.getHistoricalRecordReason());
                put(facts, "description", edge.getDescription());
                put(facts, "assertedGenerations", edge.getAssertedGenerations());
                edges.add(new GenealogyExcelWorkbook.RelationRow(0, "M" + edge.getFromMember().getId(),
                        "M" + edge.getToMember().getId(), facts));
            }
        }
        return file("vietlineage-tree-" + treeId + ".xlsx", workbook.write(people, edges));
    }

    @Override
    public GenealogyExcelResponse.Preview preview(Long treeId, byte[] bytes) {
        FamilyTree tree = readOwner(treeId);
        Plan plan = plan(tree, bytes);
        var warnings = new ArrayList<>(List.of(
                "Append only: every row creates a new member or relationship.",
                "Only relationships between workbook members are accepted.",
                "Review the file locally; account links, branches, media and evidence attachments are not imported."));
        for (var edge : plan.edges()) {
            if (edge.getHistoricalRecordReason() != null) {
                warnings.add("HISTORICAL_PARTNERSHIP_ATTESTATION_REQUIRED:"
                        + plan.keys().get(edge.getFromMember().getId()) + ":"
                        + plan.keys().get(edge.getToMember().getId()));
            }
        }
        return new GenealogyExcelResponse.Preview(treeId, tree.getVersion(), plan.previewHash(),
                plan.people().size(), plan.edges().size(), warnings);
    }

    @Override
    @Transactional(isolation = Isolation.DEFAULT)
    public GenealogyExcelResponse.Result confirm(Long treeId, byte[] bytes, long version, String hash, String key) {
        if (version < 0 || hash == null || !hash.matches("[0-9a-f]{64}")
                || key == null || !key.matches("[A-Za-z0-9_-]{16,128}")) throw invalid("Invalid confirmation");
        FamilyTree tree = authorization.lockTreeForWrite(treeId);
        Long actor = caller.caller().getId();
        if (bytes == null || bytes.length > GenealogyExcelWorkbook.MAX_FILE_BYTES) throw invalid("Invalid workbook");
        String fileHash = digest(bytes);
        var prior = imports.findByTreeIdAndIdempotencyKey(treeId, key);
        if (prior.isPresent()) {
            var row = prior.get();
            if (!row.getActorUserId().equals(actor) || !row.getFileSha256().equals(fileHash)
                    || !row.getPreviewHash().equals(hash) || row.getTreeVersionBefore() != version) throw conflict("Idempotency key already used");
            return result(row);
        }
        if (tree.getVersion() != version) throw conflict("Tree changed; preview again");
        Plan plan = plan(tree, bytes);
        if (!plan.previewHash().equals(hash)) throw conflict("File or preview changed");
        Map<String, FamilyMember> actual = new HashMap<>();
        for (var entry : plan.people().entrySet()) {
            Long id = memberService.createMember(entry.getValue()).getId();
            actual.put(entry.getKey(), members.findById(id).orElseThrow());
        }
        List<FamilyRelationship> written = new ArrayList<>();
        for (var e : plan.edges()) {
            var from = actual.get(plan.keys().get(e.getFromMember().getId()));
            var to = actual.get(plan.keys().get(e.getToMember().getId()));
            e.setFromMember(from);
            e.setToMember(to);
            normalize(e);
            written.add(e);
        }
        // Recheck actual ids under the clan/tree lock, without auto-creating or changing existing edges.
        invariants.validateAll(written);
        invariants.validateNewPartnerships(written, written);
        relationships.saveAllAndFlush(written);
        for (var e : written) {
            audit.record(tree, "CREATE", "RELATIONSHIP", e.getId(), null, e.getVersion());
            if (e.getHistoricalRecordReason() != null) {
                audit.record(tree, "ATTEST_HISTORY", "RELATIONSHIP", e.getId(), null, e.getVersion());
            }
        }
        tree.setUpdatedAt(BusinessTime.nowUtc());
        em.flush();
        var row = imports.saveAndFlush(GenealogyExcelImport.builder().clanId(tree.getClan().getId())
                .treeId(treeId).actorUserId(actor).idempotencyKey(key).fileSha256(fileHash).previewHash(hash)
                .treeVersionBefore(version).treeVersionAfter(tree.getVersion())
                .importedMemberCount(actual.size()).importedRelationshipCount(written.size()).status("COMPLETED")
                .resultJson(json.createObjectNode().put("members", actual.size()).put("relationships", written.size()).toString()).build());
        audit.record(tree, "IMPORT", "GENEALOGY_EXCEL", row.getId(), version, tree.getVersion());
        return result(row);
    }

    private Plan plan(FamilyTree tree, byte[] bytes) {
        var parsed = workbook.read(bytes);
        String fileHash = digest(bytes);
        if (imports.existsByTreeIdAndFileSha256(tree.getId(), fileHash)) throw conflict("Workbook already imported");
        Long clanId = tree.getClan().getId();
        if (members.countByFamilyTreeClanId(clanId) + parsed.members().size() > entitlements.memberLimitForImport(clanId)) {
            throw conflict("Member quota would be exceeded");
        }
        Map<String, CreateFamilyMemberRequest> people = new LinkedHashMap<>();
        Map<String, FamilyMember> temporary = new LinkedHashMap<>();
        Map<Long, String> keys = new HashMap<>();
        long next = -1;
        for (var row : parsed.members()) {
            if (people.containsKey(row.key())) throw invalid("Duplicate member key at row " + row.row());
            CreateFamilyMemberRequest p;
            try {
                p = profiles.validate(row.profile(), tree);
            } catch (RuntimeException failure) {
                throw invalid("Invalid profile at Members row " + row.row());
            }
            // Conservative duplicate gate: same folded name and compatible exact/unknown birth date.
            String name = VietnameseNameNormalizer.search(p.getFullName());
            if (!p.isUnknownName()) {
                boolean duplicate = people.values().stream().anyMatch(other -> !other.isUnknownName()
                        && name.equals(VietnameseNameNormalizer.search(other.getFullName()))
                        && sameBirth(p.getDateOfBirth(), other.getDateOfBirth()));
                if (duplicate) throw invalid("Potential duplicate at Members row " + row.row());
            }
            people.put(row.key(), p);
            FamilyMember m = new FamilyMember();
            m.setId(next--);
            m.setFamilyTree(tree);
            profiles.apply(m, p);
            temporary.put(row.key(), m);
            keys.put(m.getId(), row.key());
        }
        var names = people.values().stream().filter(p -> !p.isUnknownName())
                .map(p -> VietnameseNameNormalizer.search(p.getFullName())).distinct().toList();
        if (!names.isEmpty()) {
            var existing = em.createQuery("select m from FamilyMember m where m.familyTree.clan.id=:clan "
                    + "and m.normalizedName in :names and m.unknownName=false", FamilyMember.class)
                    .setParameter("clan", clanId).setParameter("names", names).setMaxResults(5001).getResultList();
            if (existing.size() > 5000) throw invalid("Too many potential duplicates to validate");
            for (var p : people.values()) {
                if (p.isUnknownName()) continue;
                if (existing.stream().anyMatch(m -> VietnameseNameNormalizer.search(p.getFullName()).equals(m.getNormalizedName())
                        && sameBirth(p.getDateOfBirth(), m.getDateOfBirth()))) throw conflict("Potential duplicate member already exists in clan");
            }
        }
        List<FamilyRelationship> edges = new ArrayList<>();
        Set<String> edgeKeys = new HashSet<>();
        for (var row : parsed.relations()) {
            var from = temporary.get(row.from());
            var to = temporary.get(row.to());
            if (from == null || to == null || from == to) throw invalid("Unknown or self relationship at row " + row.row());
            var facts = row.facts().deepCopy();
            // DTO validation requires positive ids; these placeholders are never persisted.
            facts.put("fromMemberId", 1L);
            facts.put("toMemberId", 2L);
            CreateFamilyRelationshipRequest data;
            try {
                data = json.treeToValue(facts, CreateFamilyRelationshipRequest.class);
                relationshipValidator.validateRequest(data);
                relationshipValidator.validateParentageKindApplicability(data);
                boolean partnership = RelationshipType.isPartnership(data.getRelationshipType());
                boolean parentEpisode = data.getRelationshipType() == RelationshipType.PARENT_CHILD
                        && data.getParentageKind() != ParentageKind.BIOLOGICAL;
                if (partnership || parentEpisode) {
                    if (data.getEpisode() == null) throw invalid("Episode required");
                    relationshipValidator.validatePartnershipRules(data);
                    relationshipValidator.validateEpisodeRules(data, parentEpisode, data.getEpisode());
                } else relationshipValidator.validateNoEpisode(data);
            } catch (Exception failure) {
                throw invalid("Invalid relationship at row " + row.row());
            }
            var edge = FamilyRelationship.builder().familyTree(tree).fromMember(from).toMember(to)
                    .relationshipType(data.getRelationshipType()).parentageKind(data.getParentageKind())
                    .parentRole(data.getParentRole()).status(data.getStatus() == null ? RelationshipStatus.ACCEPTED : data.getStatus())
                    .visibility(data.getVisibility()).partnershipState(data.getPartnershipState())
                    .episode(data.getEpisode()).validFrom(data.getValidFrom()).validUntil(data.getValidUntil())
                    .sourceNote(data.getSourceNote().strip()).description(data.getDescription())
                    .historicalRecordReason(data.getHistoricalRecordReason())
                    .assertedGenerations(data.getAssertedGenerations()).build();
            normalize(edge);
            if (!edgeKeys.add(invariants.canonicalKey(edge))) throw invalid("Duplicate relationship at row " + row.row());
            edges.add(edge);
        }
        invariants.validateAll(edges);
        invariants.validateNewPartnerships(edges, edges);
        // Preserve the normal event/genealogy rule: accepted biological parents must have an
        // accepted partnership and both explicit parent-child edges. Never invent an edge.
        for (var edge : edges) {
            if (edge.getStatus() != RelationshipStatus.ACCEPTED || edge.getRelationshipType() != RelationshipType.PARENT_CHILD
                    || edge.getParentageKind() != ParentageKind.BIOLOGICAL) continue;
            boolean paired = edges.stream().anyMatch(other -> other != edge
                    && other.getStatus() == RelationshipStatus.ACCEPTED && other.getRelationshipType() == RelationshipType.PARENT_CHILD
                    && other.getParentageKind() == ParentageKind.BIOLOGICAL && other.getToMember() == edge.getToMember()
                    && other.getFromMember() != edge.getFromMember()
                    && edges.stream().anyMatch(partner -> partner.getStatus() == RelationshipStatus.ACCEPTED
                            && RelationshipType.isPartnership(partner.getRelationshipType())
                            && ((partner.getFromMember() == edge.getFromMember() && partner.getToMember() == other.getFromMember())
                            || (partner.getToMember() == edge.getFromMember() && partner.getFromMember() == other.getFromMember()))));
            if (!paired) throw invalid("Accepted biological parent requires both explicit parents and their partnership");
        }
        String hash = digest(("XLSX_V1:" + tree.getId() + ":" + tree.getVersion() + ":" + caller.callerId() + ":" + fileHash)
                .getBytes(StandardCharsets.UTF_8));
        return new Plan(people, edges, keys, fileHash, hash);
    }

    private boolean sameBirth(java.time.LocalDate a, java.time.LocalDate b) {
        return a == null || b == null || a.equals(b);
    }

    private void normalize(FamilyRelationship e) {
        if ((RelationshipType.isPartnership(e.getRelationshipType()) || e.getRelationshipType() == RelationshipType.SIBLING_ASSERTION)
                && e.getFromMember().getId() > e.getToMember().getId()) {
            FamilyMember from = e.getFromMember();
            e.setFromMember(e.getToMember());
            e.setToMember(from);
        }
    }

    private FamilyTree readOwner(Long id) {
        caller.caller();
        FamilyTree tree = authorization.readTree(id);
        authorization.requireWrite(tree.getClan());
        return tree;
    }

    private void put(ObjectNode node, String key, Object value) {
        if (value != null) node.set(key, json.valueToTree(value));
    }

    private String digest(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private GenealogyExcelResponse.File file(String filename, byte[] bytes) {
        return new GenealogyExcelResponse.File(filename, Base64.getEncoder().encodeToString(bytes));
    }

    private GenealogyExcelResponse.Result result(GenealogyExcelImport row) {
        return new GenealogyExcelResponse.Result(row.getId(), row.getTreeId(), row.getTreeVersionAfter(),
                row.getImportedMemberCount(), row.getImportedRelationshipCount());
    }

    private BadRequestException invalid(String message) { return new BadRequestException(message); }
    private GenealogyException conflict(String message) {
        return new GenealogyException("EXCEL_IMPORT_CONFLICT", message, HttpStatus.CONFLICT);
    }
}
