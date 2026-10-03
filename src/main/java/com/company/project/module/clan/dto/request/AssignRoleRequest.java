package com.company.project.module.clan.dto.request;

import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

@Getter @Setter
public class AssignRoleRequest {
    @NotNull
    private Long roleId;
}

