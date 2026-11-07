package com.company.project.module.familytree.dto.request;

import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.RelationshipType;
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
public class CreateGenealogyLinkRequest {
    @NotNull
    @Positive
    private Long targetClanId;

    @NotNull
    @Positive
    private Long sourceMemberId;

    @NotNull
    @Positive
    private Long targetMemberId;

    @NotNull
    private RelationshipType relationshipType;

    private ParentRole parentRole;

    private ParentageKind parentageKind;

    @Size(max = 1000)
    private String note;
}
