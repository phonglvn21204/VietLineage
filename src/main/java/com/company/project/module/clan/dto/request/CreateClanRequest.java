package com.company.project.module.clan.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class CreateClanRequest {
    @NotBlank
    @Size(min = 2, max = 255)
    private String name;

    @Size(max = 50)
    private String code;

    @Size(max = 2000)
    private String description;

    @Size(max = 512)
    private String avatarUrl;

    @Size(max = 512)
    private String coverUrl;
}

