package com.company.project.module.familytree.dto.request;

import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.RelationshipType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateGenealogyLinkInvitationRequest {
    @NotNull(message = "memberId is required")
    @Positive(message = "memberId must be positive")
    private Long memberId;

    @NotNull(message = "relationshipType is required")
    private RelationshipType relationshipType;

    private ParentRole parentRole;

    private ParentageKind parentageKind;

    @Size(max = 1000, message = "note must not exceed 1000 characters")
    private String note;

    @Min(value = 1, message = "expiresInDays must be at least 1")
    @Max(value = 30, message = "expiresInDays must not exceed 30")
    private Integer expiresInDays;
}
