package com.company.project.module.familytree.dto.response;

public record TreeNavigationGraphResponse(Long linkId, String label, Long sourceTreeId, Long targetTreeId,
        String targetTreeName, String targetClanName, FamilyGraphResponse graph) {
}
