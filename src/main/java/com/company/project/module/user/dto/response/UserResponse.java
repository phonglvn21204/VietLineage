package com.company.project.module.user.dto.response;

import com.company.project.module.user.enums.UserStatus;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserResponse {
    private Long id;
    private String email;
    private String fullName;
    private String phone;
    private String avatarUrl;
    private UserStatus status;
    private boolean phoneVerified;
    private boolean emailVerified;
}

