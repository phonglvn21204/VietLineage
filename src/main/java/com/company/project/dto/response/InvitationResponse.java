package com.company.project.dto.response;

import com.company.project.entity.enums.InvitationStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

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
