package com.company.project.module.user.service.impl;

import com.company.project.common.exception.DuplicateResourceException;
import com.company.project.common.exception.BadRequestException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.common.exception.UnauthorizedException;
import com.company.project.module.user.dto.request.CreateUserRequest;
import com.company.project.module.user.dto.request.UpdateUserRequest;
import com.company.project.module.user.dto.response.UserResponse;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.user.mapper.UserMapper;
import com.company.project.module.user.repository.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceImplTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private UserMapper userMapper;

    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private UserServiceImpl userService;

    @Test
    void createUser_success() {
        CreateUserRequest request = new CreateUserRequest();
        request.setEmail("a@b.com");
        request.setPassword("Password1");
        request.setFullName("Test User");
        User entity = User.builder().email("a@b.com").build();
        User saved = User.builder().id(1L).email("a@b.com").status(UserStatus.ACTIVE).build();
        when(userRepository.existsByEmail("a@b.com")).thenReturn(false);
        when(userMapper.toEntity(request)).thenReturn(entity);
        when(passwordEncoder.encode("Password1")).thenReturn("hashed-Password1");
        when(userRepository.save(entity)).thenReturn(saved);
        when(userMapper.toResponse(saved)).thenReturn(UserResponse.builder().id(1L).email("a@b.com").build());

        UserResponse result = userService.createUser(request);

        assertThat(result.getId()).isEqualTo(1L);
        assertThat(entity.getPasswordHash()).isEqualTo("hashed-Password1");
        assertThat(entity.getPasswordHash()).isNotEqualTo("Password1");
        verify(passwordEncoder).encode("Password1");
        verify(userRepository).save(entity);
    }

    @Test
    void createUser_duplicateEmail_throws() {
        CreateUserRequest request = new CreateUserRequest();
        request.setEmail("dup@b.com");
        when(userRepository.existsByEmail("dup@b.com")).thenReturn(true);

        assertThatThrownBy(() -> userService.createUser(request))
                .isInstanceOf(DuplicateResourceException.class);
    }

    @Test
    void getUserById_notFound_throws() {
        when(userRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.getUserById(99L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void legacyProfileUpdateRejectsPhoneAndInactiveAccounts() {
        UpdateUserRequest phone = new UpdateUserRequest();
        phone.setPhone("+84912345678");
        assertThatThrownBy(() -> userService.updateUser(1L, phone))
                .isInstanceOf(BadRequestException.class).hasMessageContaining("phone OTP");
        UpdateUserRequest name = new UpdateUserRequest();
        name.setFullName("Updated Name");
        when(userRepository.findByIdAndStatus(1L, UserStatus.ACTIVE)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> userService.updateUser(1L, name))
                .isInstanceOf(UnauthorizedException.class);
        verify(userRepository, never()).save(any());
    }

    @Test
    void legacyProfileUpdateChangesOnlyExplicitFields() {
        User user = User.builder().id(1L).fullName("Original Name")
                .avatarUrl("https://example.com/old.png").status(UserStatus.ACTIVE).build();
        when(userRepository.findByIdAndStatus(1L, UserStatus.ACTIVE)).thenReturn(Optional.of(user));
        when(userRepository.save(user)).thenReturn(user);
        when(userMapper.toResponse(user)).thenReturn(UserResponse.builder().id(1L).build());
        userService.updateUser(1L, new UpdateUserRequest());
        assertThat(user.getFullName()).isEqualTo("Original Name");
        assertThat(user.getAvatarUrl()).isEqualTo("https://example.com/old.png");
        UpdateUserRequest change = new UpdateUserRequest();
        change.setFullName("  Updated Name  ");
        change.setAvatarUrl(" https://example.com/new.png ");
        userService.updateUser(1L, change);
        assertThat(user.getFullName()).isEqualTo("Updated Name");
        assertThat(user.getAvatarUrl()).isEqualTo("https://example.com/new.png");
    }

    @Test
    void deactivationRequiresActiveRowAndPersistsInactiveStatus() {
        when(userRepository.findByIdAndStatus(1L, UserStatus.ACTIVE)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> userService.deactivateUser(1L))
                .isInstanceOf(ResourceNotFoundException.class);
        User user = User.builder().id(1L).status(UserStatus.ACTIVE).build();
        when(userRepository.findByIdAndStatus(1L, UserStatus.ACTIVE)).thenReturn(Optional.of(user));
        userService.deactivateUser(1L);
        assertThat(user.getStatus()).isEqualTo(UserStatus.INACTIVE);
        verify(userRepository).save(user);
    }
}

