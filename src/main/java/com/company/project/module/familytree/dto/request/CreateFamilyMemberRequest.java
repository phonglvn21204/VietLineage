package com.company.project.module.familytree.dto.request;

import com.company.project.common.exception.BadRequestException;
import com.company.project.module.familytree.entity.GenealogyDate;
import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.LifeStatus;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.databind.JsonNode;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
public class CreateFamilyMemberRequest {
    private GenealogyDate deathAnniversary;
    @NotNull private Long familyTreeId;

    @NotBlank
    @Size(min = 1, max = 255)
    private String fullName;

    private Gender gender;
    private GenealogyDate birthDate;
    private GenealogyDate deathDate;
    @NotNull private LifeStatus lifeStatus = LifeStatus.UNKNOWN;
    @NotNull private GenealogyVisibility visibility = GenealogyVisibility.MEMBERS_ONLY;
    private boolean unknownName;

    @Valid
    @NotNull
    @Size(max = 30)
    private List<MemberNameRequest> names = new ArrayList<>();

    private LocalDate dateOfBirth;
    private LocalDate dateOfDeath;

    @Size(max = 5000)
    private String biography;

    @Size(max = 255)
    private String hometown;

    @Size(max = 512)
    private String avatarUrl;

    @Min(1)
    @Max(1000)
    private Integer generationLevel;

    private Long userId;

    @JsonAnySetter
    public void rejectUnknown(String field, JsonNode value) {
        throw new BadRequestException("Unsupported member field");
    }
}
