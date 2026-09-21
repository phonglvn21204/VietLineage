package com.company.project.service.impl;

import com.company.project.dto.request.CreateUserRequest;
import com.company.project.dto.response.UserResponse;
import com.company.project.exception.DuplicateResourceException;
import com.company.project.service.AuthService;
import com.company.project.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
class AuthServiceImpl implements AuthService {

    private final UserService userService;

    @Override
    @Transactional
    public UserResponse register(CreateUserRequest request) {
        if (request.getEmail() != null) {
            request.setEmail(request.getEmail().trim().toLowerCase());
        }
        log.info("Registering new account");
        try {
            return userService.createUser(request);
        } catch (DuplicateResourceException ex) {
            // ponytail: generic message so responses don't confirm which emails exist
            throw new DuplicateResourceException("Email already registered");
        }
    }
}
