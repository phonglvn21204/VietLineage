package com.company.project.module.user.dto.request;

import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter @Setter
public class UpdateUserRequest {
    @Size(min = 2, max = 100)
    private String fullName;

    @Size(max = 20)
    private String phone;

    @Size(max = 255)
    private String avatarUrl;
}

