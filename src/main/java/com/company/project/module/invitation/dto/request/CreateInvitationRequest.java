package com.company.project.module.invitation.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class CreateInvitationRequest {
    @NotNull
    private Long clanId;

    @NotNull
    private Long inviterId;

    @NotBlank
    @Email
    @Size(max = 255)
    private String inviteeEmail;

    private Long inviteeId;
}

