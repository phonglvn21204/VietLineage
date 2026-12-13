package com.company.project.module.user.controller;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.common.exception.BadRequestException;
import com.company.project.module.auth.service.AuthService;
import com.company.project.module.user.dto.request.UpdateMyProfileRequest;
import com.company.project.module.user.dto.request.UpdateUserRequest;
import com.company.project.module.user.dto.response.UserResponse;
import com.company.project.module.user.service.UserService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UserProfileBoundaryTest {
    private final UserService users = mock(UserService.class);
    private final UserController controller = new UserController(users, mock(AuthService.class));

    @Test
    void profilePatchNeedsAnObjectWithAtLeastOneAllowedField() throws Exception {
        var json = new ObjectMapper();
        assertThatThrownBy(() -> UpdateMyProfileRequest.fromJson(null))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> UpdateMyProfileRequest.fromJson(json.readTree("[]")))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> UpdateMyProfileRequest.fromJson(json.readTree("{}")))
                .isInstanceOf(BadRequestException.class);
        assertThat(UpdateMyProfileRequest.fromJson(json.readTree("{\"avatarUrl\":null}"))
                .avatarUrlProvided()).isTrue();
    }

    @Test
    void legacyUpdateMayChangeOnlyAuthenticatedAccount() {
        UpdateUserRequest request = new UpdateUserRequest();
        request.setFullName("New Name");
        UserResponse response = UserResponse.builder().id(1L).fullName("New Name").build();
        when(users.updateUser(1L, request)).thenReturn(response);
        assertThat(controller.update(1L, 1L, request).getData().getFullName()).isEqualTo("New Name");
        verify(users).updateUser(1L, request);
        assertThatThrownBy(() -> controller.update(2L, 1L, request))
                .isInstanceOf(AccessDeniedException.class);
    }
}
