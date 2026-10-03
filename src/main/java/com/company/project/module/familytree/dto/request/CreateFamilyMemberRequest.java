package com.company.project.module.familytree.dto.request;

import com.company.project.module.familytree.enums.Gender;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

@Getter @Setter
public class CreateFamilyMemberRequest {
    @NotNull
    private Long familyTreeId;

    @NotBlank @Size(min = 2, max = 255)
    private String fullName;

    private Gender gender;
    private LocalDate dateOfBirth;
    private LocalDate dateOfDeath;

    @Size(max = 5000)
    private String biography;

    @Size(max = 255)
    private String hometown;

    @Size(max = 512)
    private String avatarUrl;

    private Integer generationLevel;
    private Long userId;
}

