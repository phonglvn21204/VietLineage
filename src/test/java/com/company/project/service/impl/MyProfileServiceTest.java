package com.company.project.service.impl;

import com.company.project.dto.request.UpdateMyProfileRequest;
import com.company.project.dto.response.UserResponse;
import com.company.project.entity.User;
import com.company.project.entity.enums.UserStatus;
import com.company.project.exception.BadRequestException;
import com.company.project.exception.UnauthorizedException;
import com.company.project.mapper.UserMapper;
import com.company.project.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MyProfileServiceTest {

    @Mock private UserRepository users;
    @Mock private UserMapper mapper;
    @Mock private PasswordEncoder encoder;
    @InjectMocks private UserServiceImpl service;

    private User user;

    @BeforeEach
    void setup() {
        user = User.builder()
                .id(21L)
                .email("owner@example.com")
                .googleSubject("google-stable-id")
                .passwordHash("hashed-secret")
                .phone("+84912345678")
                .verifiedPhone("+84912345678")
                .phoneVerified(true)
                .emailVerified(true)
                .fullName("Original Name")
                .avatarUrl("https://example.com/avatar.png")
                .status(UserStatus.ACTIVE)
                .build();
    }

    private void stubPersistence() {
        when(users.findByIdAndStatus(21L, UserStatus.ACTIVE))
                .thenReturn(Optional.of(user));
        when(users.save(user)).thenReturn(user);
        when(mapper.toResponse(user))
                .thenReturn(UserResponse.builder().id(21L).fullName("Updated Name").build());
    }

    @Test
    void patchName_preservesVerifiedPhoneEmailAndGoogleSubject() {
        stubPersistence();
        service.updateMyProfile(21L,
                new UpdateMyProfileRequest(true, " Updated Name ", false, null));
        assertThat(user.getFullName()).isEqualTo("Updated Name");
        assertThat(user.getAvatarUrl()).isEqualTo("https://example.com/avatar.png");
        assertThat(user.getEmail()).isEqualTo("owner@example.com");
        assertThat(user.getVerifiedPhone()).isEqualTo("+84912345678");
        assertThat(user.isPhoneVerified()).isTrue();
        assertThat(user.getGoogleSubject()).isEqualTo("google-stable-id");
        assertThat(user.getPasswordHash()).isEqualTo("hashed-secret");
        verify(users).findByIdAndStatus(21L, UserStatus.ACTIVE);
    }

    @Test
    void patchNullAvatar_clearsAvatar() {
        stubPersistence();
        service.updateMyProfile(21L,
                new UpdateMyProfileRequest(false, null, true, null));
        assertThat(user.getAvatarUrl()).isNull();
        assertThat(user.getFullName()).isEqualTo("Original Name");
    }

    @Test
    void invalidName_doesNotAcquireOrModifyUserRow() {
        assertThatThrownBy(() -> service.updateMyProfile(21L,
                new UpdateMyProfileRequest(true, " ", true,
                        "https://example.com/new.png")))
                .isInstanceOf(BadRequestException.class);
        verify(users, never()).findByIdAndStatus(anyLong(), any());
        verify(users, never()).save(any());
    }

    @Test
    void invalidAvatar_doesNotAcquireOrModifyUserRow() {
        assertThatThrownBy(() -> service.updateMyProfile(21L,
                new UpdateMyProfileRequest(true, "Updated Name", true,
                        "javascript:alert(1)")))
                .isInstanceOf(BadRequestException.class);
        verify(users, never()).findByIdAndStatus(anyLong(), any());
        verify(users, never()).save(any());
    }

    @Test
    void inactiveAccount_rejectedEvenWhenServiceCalledDirectly() {
        when(users.findByIdAndStatus(21L, UserStatus.ACTIVE))
                .thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.updateMyProfile(21L,
                new UpdateMyProfileRequest(true, "Updated Name", false, null)))
                .isInstanceOf(UnauthorizedException.class);
        verify(users, never()).save(any());
    }
}
