package com.company.project.controller;

import com.company.project.dto.request.ChangePasswordRequest;
import com.company.project.dto.request.CreateUserRequest;
import com.company.project.dto.request.UpdateUserRequest;
import com.company.project.dto.request.UpdateMyProfileRequest;
import com.company.project.dto.response.ApiResponse;
import com.company.project.dto.response.PageResponse;
import com.company.project.dto.response.UserResponse;
import com.company.project.entity.enums.UserStatus;
import com.company.project.exception.AccessDeniedException;
import com.company.project.service.AuthService;
import com.company.project.service.UserService;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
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
    public ApiResponse<UserResponse> getById(@PathVariable Long id) {
        return ApiResponse.success(userService.getUserById(id));
    }

    @GetMapping
    public ApiResponse<PageResponse<UserResponse>> getAll(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) UserStatus status) {
        Pageable pageable = PageRequest.of(page, size, Sort.by("id").descending());
        if (status != null) {
            return ApiResponse.success(userService.getUsersByStatus(status, pageable));
        }
        return ApiResponse.success(userService.getAllUsers(pageable));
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
