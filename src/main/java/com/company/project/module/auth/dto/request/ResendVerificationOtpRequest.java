package com.company.project.module.auth.dto.request;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ResendVerificationOtpRequest {
    @JsonDeserialize(using = TrimmedEmailDeserializer.class)
    @NotBlank
    @Email
    @Size(max = 255)
    private String email;
}

