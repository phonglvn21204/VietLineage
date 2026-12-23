package com.company.project.module.familytree.dto.response;

/** Small polling response; full detail performs disclosure and preview validation. */
public record GenealogyImportStatusResponse(Long id, long version, String status) {}
