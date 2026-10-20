package com.company.project.module.familytree.validator;

import com.company.project.common.exception.BadRequestException;
import com.company.project.module.familytree.dto.request.EvidenceRequest;
import com.company.project.module.familytree.entity.SourceEvidence;

import java.net.URI;
import java.util.HashSet;
import java.util.List;

/** Validates evidence request fields before they are applied to a profile. */
public final class EvidenceRequestValidator {
    private EvidenceRequestValidator() {}

    public static void checkSourceUrl(String sourceUrl) {
        if (sourceUrl != null && !sourceUrl.isBlank()) {
            try {
                var uri = URI.create(sourceUrl);
                if (!("http".equalsIgnoreCase(uri.getScheme())
                                || "https".equalsIgnoreCase(uri.getScheme()))
                        || uri.getHost() == null
                        || uri.getUserInfo() != null) {
                    throw new IllegalArgumentException();
                }
            } catch (IllegalArgumentException ex) {
                throw new BadRequestException("Invalid source URL");
            }
        }
    }

    public static void checkRelationshipIds(List<Long> relationshipIds) {
        if (new HashSet<>(relationshipIds).size() != relationshipIds.size()) {
            throw new BadRequestException("Duplicate relationship attachment");
        }
    }

    public static void checkExpectedVersion(Long expectedVersion) {
        if (expectedVersion == null) {
            throw new BadRequestException("expectedVersion is required");
        }
    }

    public static void checkMemberUnchanged(SourceEvidence source, EvidenceRequest request) {
        if (!source.getFamilyMember().getId().equals(request.getMemberId())) {
            throw new BadRequestException("Evidence cannot move to another profile");
        }
    }
}
