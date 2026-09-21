package com.company.project.service;

import com.company.project.dto.request.CreateUserRequest;
import com.company.project.dto.response.UserResponse;

public interface AuthService {
    UserResponse register(CreateUserRequest request);
}
