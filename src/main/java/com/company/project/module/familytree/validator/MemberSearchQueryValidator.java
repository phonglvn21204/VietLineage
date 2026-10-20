package com.company.project.module.familytree.validator;

import com.company.project.common.exception.BadRequestException;
import com.company.project.module.familytree.dto.request.MemberSearchRequest;
import com.company.project.module.familytree.enums.GraphDirection;

/** Validates member search paging, query tokens and graph filter combinations. */
public final class MemberSearchQueryValidator {
    private static final int MAX_TOKENS = 8;

    private MemberSearchQueryValidator() {}

    public static void validatePaging(MemberSearchRequest request) {
        if ((long) request.getPage() * request.getSize() > Integer.MAX_VALUE) {
            throw new BadRequestException("Page offset is too large");
        }
    }

    public static void validateQuery(MemberSearchRequest request) {
        if (!request.getQ().isEmpty()
                && request.getQ().split(" ").length > MAX_TOKENS) {
            throw new BadRequestException("Search supports at most 8 tokens");
        }
        if (request.getBirthYearFrom() != null
                && request.getBirthYearTo() != null
                && request.getBirthYearFrom() > request.getBirthYearTo()) {
            throw new BadRequestException("Birth year range is reversed");
        }
    }

    public static void validateGraphFilters(MemberSearchRequest request) {
        if ((request.getDirection() != null || request.getRelationType() != null)
                && request.getReferenceMemberId() == null) {
            throw new BadRequestException("Reference member is required");
        }
        if (request.getReferenceMemberId() != null
                && (request.getDirection() == null) == (request.getRelationType() == null)) {
            throw new BadRequestException("Choose direction or relationType");
        }
        if (request.getDirection() == GraphDirection.FAMILY) {
            throw new BadRequestException("Search direction supports ANCESTORS or DESCENDANTS");
        }
        if ((request.getGenerationFrom() != null || request.getGenerationTo() != null)
                && request.getRootMemberId() == null) {
            throw new BadRequestException("Generation requires rootMemberId");
        }
        if (request.getRootMemberId() != null
                && request.getGenerationFrom() == null
                && request.getGenerationTo() == null) {
            throw new BadRequestException("Specify generation bounds");
        }
        if (request.getGenerationFrom() != null
                && request.getGenerationTo() != null
                && request.getGenerationFrom() > request.getGenerationTo()) {
            throw new BadRequestException("Generation range is reversed");
        }
    }
}
