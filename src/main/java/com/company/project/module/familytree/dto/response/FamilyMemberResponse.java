package com.company.project.module.familytree.dto.response;

import com.company.project.module.familytree.entity.GenealogyDate;
import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.LifeStatus;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FamilyMemberResponse {
    private Long id;
    private Long importedToTreeId;
    private long version;
    private GenealogyDate birthDate;
    private GenealogyDate deathDate;
    private GenealogyDate deathAnniversary;
    @Builder.Default private String anniversarySchedulingStatus = "NOT_SCHEDULED";
    private LifeStatus lifeStatus;
    private GenealogyVisibility visibility;
    private boolean unknownName;
    private boolean archived;
    private boolean erasurePending;
    private boolean directIdentifiersRemoved;
    private Long mergedIntoId;
    private List<MemberNameResponse> names;
    // Lunar conversion is deliberately absent until a verified converter is available.
    @Builder.Default private String lunarConversionStatus = "NOT_CONVERTED";
    private Long familyTreeId;
    private Long userId;
    private String fullName;
    private Gender gender;
    private LocalDate dateOfBirth;
    private LocalDate dateOfDeath;
    private String biography;
    private String hometown;
    private String avatarUrl;
    private Integer generationLevel;
}
