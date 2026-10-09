package com.company.project.module.invitation.dto.response;

import com.company.project.module.invitation.enums.InvitationStatus;
import lombok.*;

import java.time.LocalDateTime;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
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

