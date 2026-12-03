package com.company.project.module.auth.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class GoogleLinkRequest {
    @NotBlank
    @Size(max = 8192)
    private String idToken;

    @NotBlank
    @Size(max = PasswordPolicy.MAX_LENGTH)
    private String currentPassword;
}
