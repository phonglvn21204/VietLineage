package com.company.project.module.familytree.dto.request;

import com.company.project.common.exception.BadRequestException;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.databind.JsonNode;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.ParentRole;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record BranchMemberCreateRequest(
        @NotNull @Min(0) Long expectedTreeVersion,
        @NotNull @Valid CreateFamilyMemberRequest member,
        @NotNull @Min(1) Long parentMemberId,
        @NotNull ParentageKind parentageKind,
        @NotNull ParentRole parentRole,
        @Min(1) Long otherParentId,
        @NotBlank @Size(max = 2000) String sourceNote) {
    @JsonAnySetter
    public void rejectUnknown(String field, JsonNode value) {
        throw new BadRequestException("Unsupported branch member field");
    }
}
