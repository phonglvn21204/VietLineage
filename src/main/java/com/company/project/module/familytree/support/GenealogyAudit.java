package com.company.project.module.familytree.support;

import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.DuplicateSuggestion;
import com.company.project.module.familytree.enums.DuplicateReviewAction;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.company.project.module.familytree.entity.ModificationHistory;
import com.company.project.module.familytree.repository.ModificationHistoryRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Component;

/** Metadata only: no names, contact details, private document URLs or copied profile JSON. */
@Component
@RequiredArgsConstructor
public class GenealogyAudit {
    private final ModificationHistoryRepository histories;
    private final ClanAuthorization caller;
    private final ObjectMapper json;

    public void review(FamilyTree tree, DuplicateSuggestion row, DuplicateReviewAction action, Long before) {
        var after = json.createObjectNode().put("version", row.getVersion())
                .put("status", row.getStatus().name()).put("sourceMemberId", row.getSourceMember().getId())
                .put("duplicateMemberId", row.getDuplicateMember().getId())
                .put("detectionMethod", row.getDetectionMethod()).put("observedTreeVersion", row.getObservedTreeVersion())
                .put("observedSourceVersion", row.getObservedSourceVersion())
                .put("observedDuplicateVersion", row.getObservedDuplicateVersion());
        histories.save(ModificationHistory.builder().familyTree(tree).actor(caller.caller())
                .actionType("DUPLICATE_" + action.name()).entityType("DUPLICATE_REVIEW").entityId(row.getId())
                .oldValue(before == null ? null : json.createObjectNode().put("version", before).toString())
                .newValue(after.toString()).build());
    }

    public void record(
            FamilyTree tree, String action, String type, Long id, Long before, Long after) {
        histories.save(
                ModificationHistory.builder()
                        .familyTree(tree)
                        .actor(caller.caller())
                        .actionType(action)
                        .entityType(type)
                        .entityId(id)
                        .oldValue(before == null ? null : "{\"version\":" + before + "}")
                        .newValue(after == null ? null : "{\"version\":" + after + "}")
                        .build());
    }
}
