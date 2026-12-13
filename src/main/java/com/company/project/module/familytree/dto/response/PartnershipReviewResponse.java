package com.company.project.module.familytree.dto.response;

/** Owner-only review hints; no private ancestry or source text. */
public record PartnershipReviewResponse(Long relationshipId, String status) {}
