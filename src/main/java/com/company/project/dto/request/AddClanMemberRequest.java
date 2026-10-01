package com.company.project.dto.request;

import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

@Getter @Setter
public class AddClanMemberRequest {
    @NotNull
    private Long userId;

    private Long roleId;
}
