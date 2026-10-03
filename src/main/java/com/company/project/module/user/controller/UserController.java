package com.company.project.module.user.controller;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.common.response.ApiResponse;
import com.company.project.module.auth.dto.request.ChangePasswordRequest;
import com.company.project.module.auth.service.AuthService;
import com.company.project.module.user.dto.request.CreateUserRequest;
import com.company.project.module.user.dto.request.UpdateMyProfileRequest;
import com.company.project.module.user.dto.request.UpdateUserRequest;
import com.company.project.module.user.dto.response.UserResponse;
import com.company.project.module.user.service.UserService;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
@Slf4j
public class UserController {
    private final UserService userService;
    private final AuthService authService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<UserResponse> create(@Valid @RequestBody CreateUserRequest request) {
        return ApiResponse.success(userService.createUser(request));
    }

    @GetMapping("/me")
    public ApiResponse<UserResponse> getMe(@AuthenticationPrincipal Long userId) {
        return ApiResponse.success(userService.getUserById(userId));
    }

    /** Updates only the authenticated user; sensitive account fields are forbidden. */
    @PatchMapping("/me")
    public ApiResponse<UserResponse> updateMe(
            @AuthenticationPrincipal Long userId,
            @RequestBody JsonNode body) {
        return ApiResponse.success(userService.updateMyProfile(
                userId, UpdateMyProfileRequest.fromJson(body)));
    }

    @PutMapping("/me/password")
    public ApiResponse<Void> changePassword(
            @AuthenticationPrincipal Long userId,
            @Valid @RequestBody ChangePasswordRequest request) {
        authService.changePassword(userId, request);
        return ApiResponse.success("Password changed", null);
    }

    @GetMapping("/{id}")
    public ApiResponse<UserResponse> getById(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long id) {
        if (!id.equals(userId)) {
            throw new AccessDeniedException("Forbidden");
        }
        return ApiResponse.success(userService.getUserById(id));
    }

    @GetMapping
    public void getAll() {
        throw new AccessDeniedException("Forbidden");
    }

    @PutMapping("/{id}")
    public ApiResponse<UserResponse> update(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long id,
            @Valid @RequestBody UpdateUserRequest request) {
        if (!id.equals(userId)) {
            throw new AccessDeniedException("Forbidden");
        }
        return ApiResponse.success(userService.updateUser(id, request));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deactivate(@AuthenticationPrincipal Long userId, @PathVariable Long id) {
        if (!id.equals(userId)) {
            throw new AccessDeniedException("Forbidden");
        }
        userService.deactivateUser(id);
    }
}

