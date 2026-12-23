package com.company.project.module.familytree.service.impl;

import com.company.project.module.familytree.dto.request.GenealogyImportCommands;
import com.company.project.module.familytree.entity.GenealogyImport;
import com.company.project.module.familytree.enums.BranchStatus;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.support.GenealogyImportAccess;
import com.company.project.module.familytree.support.GenealogyImportDiagram;
import com.company.project.module.familytree.support.GenealogyImportInventory;
import com.company.project.module.familytree.support.GenealogyImportMatcher;
import com.company.project.module.familytree.support.GenealogyImportProfiles;
import com.company.project.module.familytree.validator.GenealogyImportInput;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
@RequiredArgsConstructor
class GenealogyImportDrafts {
    private final GenealogyImportInventory inventory;
    private final GenealogyImportPlanning planning;
    private final GenealogyImportProfiles profiles;
    private final ObjectMapper json;

    GenealogyImportCommands.Plan create(GenealogyImport r, GenealogyImportCommands.Draft command) {
        if (r.getTargetTreeId() == null) {
            GenealogyImportAccess.conflict("TARGET_DISCLOSURE_REQUIRED");
        }
        var sourceDisclosure = planning.read(r.getSourceDisclosureJson());
        var targetDisclosure = planning.read(r.getTargetDisclosureJson());
        var scope = inventory.scope(r, sourceDisclosure);
        inventory.lockPeople(scope.people());
        if (scope.people().isEmpty()) {
            GenealogyImportAccess.conflict("EMPTY_SOURCE_SCOPE");
        }
        var sourceFields = GenealogyImportProfiles.fields(sourceDisclosure);
        var targetFields = GenealogyImportProfiles.fields(targetDisclosure);
        var disclosedIds = GenealogyImportInventory.ids(targetDisclosure.path("memberIds"));
        var targets = inventory.members(r.getTargetTreeId());
        List<JsonNode> sources = scope.people().stream().map(p -> (JsonNode) profiles.disclosed(p, sourceFields)).toList();
        List<JsonNode> disclosedTargets = targets.stream().filter(p -> disclosedIds.contains(p.getId()))
                .map(p -> (JsonNode) profiles.disclosed(p, targetFields)).toList();
        var suggestions = GenealogyImportMatcher.suggest(sources, disclosedTargets,
                json.valueToTree(GenealogyImportDiagram.edges(scope.internal(), json.valueToTree(sources))),
                json.valueToTree(GenealogyImportDiagram.edges(inventory.relationships(r.getTargetClanId()), json.valueToTree(disclosedTargets))));
        Map<Long, GenealogyImportCommands.MatchDecision> supplied = new HashMap<>();
        for (var decision : command.decisions() == null ? List.<GenealogyImportCommands.MatchDecision>of() : command.decisions()) {
            if (decision.sourceId() == null || !scope.ids().contains(decision.sourceId())
                    || supplied.put(decision.sourceId(), decision) != null
                    || decision.targetId() != null && !disclosedIds.contains(decision.targetId())) {
                throw GenealogyImportInput.invalid();
            }
        }
        Map<Long, List<GenealogyImportCommands.MatchSuggestion>> suggestionsBySource = new HashMap<>();
        for (var suggestion : suggestions) {
            suggestionsBySource.computeIfAbsent(suggestion.sourceId(), key -> new ArrayList<>()).add(suggestion);
        }
        List<GenealogyImportCommands.MatchDecision> decisions = new ArrayList<>();
        Map<Long, GenealogyImportCommands.MatchDecision> decisionsBySource = new HashMap<>();
        List<GenealogyImportCommands.MemberChoice> members = new ArrayList<>();
        Set<Long> used = new HashSet<>();
        for (var source : scope.people()) {
            var options = suggestionsBySource.getOrDefault(source.getId(), List.of());
            var decision = supplied.get(source.getId());
            if (decision == null) {
                Long suggested = options.stream().filter(s -> s.suggested()).map(s -> s.targetId()).findFirst().orElse(null);
                decision = new GenealogyImportCommands.MatchDecision(source.getId(), suggested, options.isEmpty());
            }
            if (decision.targetId() != null && !used.add(decision.targetId())) {
                GenealogyImportAccess.conflict("IMPORT_TARGET_ALREADY_MATCHED");
            }
            decisions.add(decision);
            decisionsBySource.put(source.getId(), decision);
            Map<String, GenealogyImportCommands.FieldChoice> fields = new HashMap<>();
            for (var field : sourceFields) {
                fields.put(field, new GenealogyImportCommands.FieldChoice("TARGET", List.of(), null));
            }
            members.add(new GenealogyImportCommands.MemberChoice(source.getId(), decision.targetId(), fields,
                    List.of(), "Identity reviewed in shared import preview; both owners must confirm"));
        }
        Set<Long> children = new HashSet<>();
        for (var edge : scope.internal()) {
            if (edge.getStatus() == RelationshipStatus.ACCEPTED && edge.getRelationshipType() == RelationshipType.PARENT_CHILD) {
                children.add(edge.getToMember().getId());
            }
        }
        Long root = command.rootSourceMemberId();
        if (root == null) {
            root = scope.people().stream().filter(p -> !children.contains(p.getId())).map(p -> p.getId()).sorted()
                    .findFirst().orElse(scope.people().get(0).getId());
        }
        if (!scope.ids().contains(root)) {
            throw GenealogyImportInput.invalid();
        }
        Long rootId = root;
        Long mappedRoot = decisionsBySource.get(rootId).targetId();
        var existing = inventory.branches(r.getTargetTreeId()).stream()
                .filter(b -> b.getRootMember() != null && b.getRootMember().getId().equals(mappedRoot)
                        && b.getStatus() == BranchStatus.ACTIVE).findFirst();
        String rootName = sources.stream().filter(p -> p.path("id").asLong() == rootId)
                .findFirst().orElseThrow().path("fullName").asText("gia phả được gửi");
        String branchName = command.branchName() == null ? "Chi " + rootName : command.branchName().trim();
        if (command.branchName() == null && branchName.length() > 120) {
            branchName = branchName.substring(0, 120);
        }
        if (branchName.isBlank() || branchName.length() > 120) {
            throw GenealogyImportInput.invalid();
        }
        List<GenealogyImportCommands.DistinctPair> distinct = new ArrayList<>();
        for (var pair : planning.candidates(scope, targets)) {
            Long sourceId = (Long) pair.get("sourceId"), targetId = (Long) pair.get("targetId");
            var decision = decisionsBySource.get(sourceId);
            if (disclosedIds.contains(targetId) && decision.reviewed() && !targetId.equals(decision.targetId())) {
                distinct.add(new GenealogyImportCommands.DistinctPair(sourceId, targetId, "Reviewed as distinct in shared preview"));
            }
        }
        Map<String, String> dependencies = new HashMap<>();
        for (String key : List.of("memberships", "accountLinks", "media", "events", "website", "finance", "subscriptions", "boundaryRelationships")) {
            dependencies.put(key, "KEEP_SOURCE");
        }
        return new GenealogyImportCommands.Plan(command.expectedVersion(), members, distinct,
                new GenealogyImportCommands.Connection("FOREST", null, null, null, null, List.of(), "Shared preview identity review"),
                new GenealogyImportCommands.BranchPlacement(root, existing.map(b -> b.getId()).orElse(null), null, branchName),
                command.visibility() == null ? "MEMBERS_ONLY" : command.visibility(), dependencies,
                new GenealogyImportCommands.Review(decisions, suggestions));
    }
}
