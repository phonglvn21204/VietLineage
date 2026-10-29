package com.company.project.module.user.mapper;

import com.company.project.module.user.dto.request.CreateUserRequest;
import com.company.project.module.user.dto.response.UserResponse;
import com.company.project.module.user.entity.User;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface UserMapper {
    UserResponse toResponse(User user);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "passwordHash", ignore = true)
    @Mapping(target = "googleSubject", ignore = true)
    @Mapping(target = "status", ignore = true)
    @Mapping(target = "platformRole", ignore = true)
    @Mapping(target = "memberships", ignore = true)
    @Mapping(target = "sentInvitations", ignore = true)
    @Mapping(target = "familyMembers", ignore = true)
    @Mapping(target = "reports", ignore = true)
    @Mapping(target = "proposals", ignore = true)
    @Mapping(target = "reviews", ignore = true)
    @Mapping(target = "modificationHistories", ignore = true)
    @Mapping(target = "posts", ignore = true)
    @Mapping(target = "notificationPreferences", ignore = true)
    @Mapping(target = "notifications", ignore = true)
    @Mapping(target = "orders", ignore = true)
    @Mapping(target = "donations", ignore = true)
    @Mapping(target = "securityLogs", ignore = true)
    @Mapping(target = "accessLogs", ignore = true)
    @Mapping(target = "auditLogs", ignore = true)
    @Mapping(target = "committeeMemberships", ignore = true)
    @Mapping(target = "receivedInvitations", ignore = true)
    @Mapping(target = "emailVerified", ignore = true)
    @Mapping(target = "passwordChangedAt", ignore = true)
    @Mapping(target = "phoneVerified", ignore = true)
    @Mapping(target = "verifiedPhone", ignore = true)
    @Mapping(target = "phone", ignore = true)
    @Mapping(target = "avatarUrl", ignore = true)
    User toEntity(CreateUserRequest request);
}


