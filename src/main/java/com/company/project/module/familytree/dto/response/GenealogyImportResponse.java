package com.company.project.module.familytree.dto.response;

import com.fasterxml.jackson.databind.JsonNode;

public record GenealogyImportResponse(
        Long id,
        long version,
        String status,
        Long sourceClanId,
        Long targetClanId,
        Long sourceTreeId,
        Long targetTreeId,
        boolean authorityCurrent,
        boolean sourceConfirmed,
        boolean targetConfirmed,
        String previewHash,
        JsonNode manifest,
        JsonNode plan,
        JsonNode result) {}
