package com.company.project.module.familytree.support;

import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Relationship topology only, limited to profiles both parties have been allowed to see. */
public final class GenealogyImportDiagram {
    private GenealogyImportDiagram() {}

    public static List<Map<String, Object>> edges(List<FamilyRelationship> relationships, JsonNode people) {
        Set<Long> visible = new HashSet<>();
        people.forEach(person -> {
            if (!person.path("unavailable").asBoolean()) visible.add(person.path("id").asLong());
        });
        return relationships.stream()
                .filter(edge -> edge.getStatus() == RelationshipStatus.ACCEPTED)
                .filter(edge -> visible.contains(edge.getFromMember().getId())
                        && visible.contains(edge.getToMember().getId()))
                .map(edge -> Map.<String, Object>of(
                        "id", edge.getId(),
                        "fromMemberId", edge.getFromMember().getId(),
                        "toMemberId", edge.getToMember().getId(),
                        "type", edge.getRelationshipType().name()))
                .toList();
    }
}
