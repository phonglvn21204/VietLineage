package com.company.project.module.familytree.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter @Setter
public class CreateFamilyTreeRequest {
    @NotNull
    private Long clanId;

    @NotBlank @Size(min = 2, max = 255)
    private String name;

    @Size(max = 2000)
    private String description;

    @Size(max = 512)
    private String avatarUrl;
}

