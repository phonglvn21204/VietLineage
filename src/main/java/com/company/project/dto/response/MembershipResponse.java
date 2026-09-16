package com.company.project.dto.response;

import com.company.project.entity.enums.MembershipStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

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
