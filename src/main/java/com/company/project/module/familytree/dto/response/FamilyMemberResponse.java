package com.company.project.module.familytree.dto.response;

import com.company.project.module.familytree.enums.Gender;
import java.time.LocalDate;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter @Setter @Builder
@NoArgsConstructor @AllArgsConstructor
public class FamilyMemberResponse {
    private Long id;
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

