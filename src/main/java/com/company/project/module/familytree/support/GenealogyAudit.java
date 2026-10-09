package com.company.project.module.familytree.support;

import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.familytree.entity.FamilyTree;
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
