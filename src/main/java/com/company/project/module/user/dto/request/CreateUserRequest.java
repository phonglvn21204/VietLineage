package com.company.project.module.user.dto.request;

import com.company.project.module.auth.dto.request.PasswordPolicy;
import com.company.project.module.auth.dto.request.TrimmedEmailDeserializer;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class CreateUserRequest {
    @JsonDeserialize(using = TrimmedEmailDeserializer.class)
    @NotBlank
    @Email
    @Size(max = 255)
    private String email;

    @NotBlank
    @Size(min = PasswordPolicy.MIN_LENGTH, max = PasswordPolicy.MAX_LENGTH)
    @Pattern(regexp = PasswordPolicy.PATTERN, message = PasswordPolicy.MESSAGE)
    private String password;

    @NotBlank
    @Size(min = 2, max = 100)
    private String fullName;

    @Size(max = 20)
    private String phone;
}

