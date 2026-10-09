package com.company.project.module.clan.dto.response;

import com.company.project.module.clan.enums.MembershipStatus;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ClanMemberCandidateResponse {
    private Long userId;
    private String fullName;
    private String email;
    private String avatarUrl;
    private boolean alreadyMember;
    private MembershipStatus membershipStatus;
    private Long roleId;
    private String roleName;
}

