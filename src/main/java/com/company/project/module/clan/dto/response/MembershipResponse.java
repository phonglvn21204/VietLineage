package com.company.project.module.clan.dto.response;

import com.company.project.module.clan.enums.MembershipStatus;
import lombok.*;

import java.time.LocalDateTime;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MembershipResponse {
    private Long id;
    private Long userId;
    private Long clanId;
    private Long roleId;
    private String roleName;
    private MembershipStatus status;
    private LocalDateTime joinedAt;
}

