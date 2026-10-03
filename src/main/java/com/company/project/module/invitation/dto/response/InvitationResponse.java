package com.company.project.module.invitation.dto.response;

import com.company.project.module.invitation.enums.InvitationStatus;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter @Setter @Builder
@NoArgsConstructor @AllArgsConstructor
public class InvitationResponse {
    private Long id;
    private Long clanId;
    private Long inviterId;
    private String inviteeEmail;
    private Long inviteeId;
    private String inviteCode;
    private InvitationStatus status;
    private LocalDateTime expiredAt;
}

