package com.company.project.module.auth.dto.request;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class LoginRequest {
    @JsonDeserialize(using = TrimmedEmailDeserializer.class)
    @NotBlank
    @Email
    private String email;

    @NotBlank
    private String password;
}

