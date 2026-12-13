package com.company.project.module.familytree.dto.request;

import com.company.project.common.exception.BadRequestException;
import com.company.project.module.familytree.entity.GenealogyDate;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.PartnershipState;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.databind.JsonNode;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class CreateFamilyRelationshipRequest {
    @NotNull private Long fromMemberId;
    @NotNull private Long toMemberId;
    @NotNull private RelationshipType relationshipType;
    private ParentageKind parentageKind;
    private ParentRole parentRole;
    private Long otherParentId;
    @NotNull private GenealogyVisibility visibility = GenealogyVisibility.MEMBERS_ONLY;
    private RelationshipStatus status;
    private PartnershipState partnershipState;
    private GenealogyDate validFrom;
    private GenealogyDate validUntil;

    @Size(max = 100)
    private String episode;

    @NotBlank
    @Size(max = 2000)
    private String sourceNote;

    @Size(max = 2000)
    private String historicalRecordReason;

    @Size(max = 255)
    private String description;

    @Min(1)
    @Max(50)
    private Integer assertedGenerations;

    @JsonAnySetter
    public void rejectUnknown(String field, JsonNode value) {
        throw new BadRequestException("Unsupported relationship field");
    }
}
