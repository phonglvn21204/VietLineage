package com.company.project.dto.request;

import com.company.project.entity.enums.ClanRoleType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter @Setter
public class CreateClanRoleRequest {
    @NotNull
    private Long clanId;

    @NotNull
    private ClanRoleType code;

    @Size(min = 2, max = 255)
    private String name;

    @Size(max = 2000)
    private String description;
}
