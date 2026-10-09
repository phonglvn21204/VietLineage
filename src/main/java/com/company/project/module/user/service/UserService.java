package com.company.project.module.user.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.user.dto.request.CreateUserRequest;
import com.company.project.module.user.dto.request.UpdateMyProfileRequest;
import com.company.project.module.user.dto.request.UpdateUserRequest;
import com.company.project.module.user.dto.response.UserResponse;
import com.company.project.module.user.enums.UserStatus;
import org.springframework.data.domain.Pageable;

public interface UserService {
    UserResponse createUser(CreateUserRequest request);

    UserResponse getUserById(Long id);

    PageResponse<UserResponse> getAllUsers(Pageable pageable);

    PageResponse<UserResponse> getUsersByStatus(UserStatus status, Pageable pageable);

    UserResponse updateUser(Long id, UpdateUserRequest request);

    UserResponse updateMyProfile(Long id, UpdateMyProfileRequest request);

    void deactivateUser(Long id);
}

