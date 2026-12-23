package com.company.project.module.familytree.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.familytree.dto.request.GenealogyImportCommands;
import com.company.project.module.familytree.dto.response.GenealogyImportPreviewResponse;
import com.company.project.module.familytree.dto.response.GenealogyImportResponse;
import com.company.project.module.familytree.dto.response.GenealogyImportStatusResponse;
import com.fasterxml.jackson.databind.JsonNode;

import org.springframework.data.domain.Pageable;

public interface GenealogyImportService {
    GenealogyImportResponse create(GenealogyImportCommands.Create command);

    GenealogyImportResponse get(Long id);

    GenealogyImportStatusResponse status(Long id);

    PageResponse<GenealogyImportResponse> list(Long clanId, Pageable pageable);

    GenealogyImportResponse accept(Long id, long version);

    GenealogyImportResponse disclose(Long id, GenealogyImportCommands.Disclosure command);

    GenealogyImportResponse plan(Long id, GenealogyImportCommands.Plan command);

    GenealogyImportResponse draft(Long id, GenealogyImportCommands.Draft command);

    GenealogyImportPreviewResponse preview(Long id, long version);

    JsonNode candidates(Long id);

    GenealogyImportResponse confirm(Long id, GenealogyImportCommands.Command command);

    GenealogyImportResponse execute(Long id, GenealogyImportCommands.Command command);

    GenealogyImportResponse cancel(Long id, GenealogyImportCommands.Command command);
}
