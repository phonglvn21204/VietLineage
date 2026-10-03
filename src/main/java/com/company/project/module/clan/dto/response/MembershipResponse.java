package com.company.project.module.clan.dto.response;

import com.company.project.module.clan.enums.MembershipStatus;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter @Setter @Builder
@NoArgsConstructor @AllArgsConstructor
public class MembershipResponse {
    private Long id;
    private Long userId;
    private Long clanId;
    private Long roleId;
    private String roleName;
    private MembershipStatus status;
    private LocalDateTime joinedAt;
}

