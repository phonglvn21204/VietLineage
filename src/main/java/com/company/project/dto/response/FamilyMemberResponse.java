package com.company.project.dto.response;

import com.company.project.entity.enums.Gender;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;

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
