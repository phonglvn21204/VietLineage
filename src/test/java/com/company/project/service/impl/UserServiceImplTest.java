package com.company.project.service.impl;

import com.company.project.dto.request.CreateUserRequest;
import com.company.project.dto.response.UserResponse;
import com.company.project.entity.User;
import com.company.project.entity.enums.UserStatus;
import com.company.project.exception.DuplicateResourceException;
import com.company.project.exception.ResourceNotFoundException;
import com.company.project.mapper.UserMapper;
import com.company.project.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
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
}
