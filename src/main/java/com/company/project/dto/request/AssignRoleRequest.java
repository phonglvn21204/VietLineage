package com.company.project.dto.request;

import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

@Getter @Setter
public class AssignRoleRequest {
    @NotNull
    private Long roleId;
}
