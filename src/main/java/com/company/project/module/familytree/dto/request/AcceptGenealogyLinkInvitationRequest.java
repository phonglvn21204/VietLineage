package com.company.project.module.familytree.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AcceptGenealogyLinkInvitationRequest {
    @NotBlank(message = "inviteCode is required")
    private String inviteCode;

    @NotNull(message = "myMemberId is required")
    @Positive(message = "myMemberId must be positive")
    private Long myMemberId;

    @Size(max = 1000, message = "note must not exceed 1000 characters")
    private String note;
}
