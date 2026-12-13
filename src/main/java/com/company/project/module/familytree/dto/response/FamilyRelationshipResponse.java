package com.company.project.module.familytree.dto.response;

import com.company.project.module.familytree.entity.GenealogyDate;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.PartnershipState;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FamilyRelationshipResponse {
    private Long id;
    private Long familyTreeId;
    private long version;
    private Long fromMemberId;
    private Long toMemberId;
    private RelationshipType relationshipType;
    private ParentageKind parentageKind;
    private ParentRole parentRole;
    private GenealogyVisibility visibility;
    private RelationshipStatus status;
    private PartnershipState partnershipState;
    private GenealogyDate validFrom;
    private GenealogyDate validUntil;
    private String episode;
    private String sourceNote;
    private String historicalRecordReason;
    private String description;
    private Integer assertedGenerations;
    @Builder.Default private List<String> warnings = List.of();
    @Builder.Default private List<PartnershipReviewResponse> affectedPartnerships = List.of();
    private boolean affectedPartnershipsTruncated;
}
