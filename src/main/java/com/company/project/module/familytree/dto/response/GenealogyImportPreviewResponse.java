package com.company.project.module.familytree.dto.response;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;

public record GenealogyImportPreviewResponse(
        Long importId,
        long version,
        String hash,
        boolean executable,
        int sourcePeople,
        int newPeople,
        int reusedPeople,
        int relationships,
        int branches,
        int evidence,
        long targetPeople,
        long memberLimit,
        List<String> blockers,
        JsonNode comparison,
        JsonNode projection,
        JsonNode dependencies) {}
