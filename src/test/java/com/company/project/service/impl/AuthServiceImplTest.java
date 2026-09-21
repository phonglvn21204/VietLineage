package com.company.project.service.impl;

import com.company.project.dto.request.CreateUserRequest;
import com.company.project.dto.request.LoginRequest;
import com.company.project.dto.response.LoginResponse;
import com.company.project.dto.response.UserResponse;
import com.company.project.entity.User;
import com.company.project.entity.enums.UserStatus;
import com.company.project.exception.DuplicateResourceException;
import com.company.project.exception.UnauthorizedException;
import com.company.project.service.UserService;
import com.company.project.config.JwtTokenProvider;
import com.company.project.mapper.UserMapper;
import com.company.project.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Locale;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceImplTest {

    @Mock
    private UserService userService;

    @Mock
    private UserRepository userRepository;

    @Mock
    private UserMapper userMapper;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtTokenProvider jwtTokenProvider;

    @InjectMocks
    private AuthServiceImpl authService;

    @Test
    void register_normalizesEmail() {
        CreateUserRequest request = new CreateUserRequest();
        request.setEmail("  New@Example.com ");
        request.setPassword("Password1");
        request.setFullName("Test User");
        when(userService.createUser(any()))
                .thenReturn(UserResponse.builder().id(1L).email("new@example.com").build());

        UserResponse result = authService.register(request);

        assertThat(result.getEmail()).isEqualTo("new@example.com");
        ArgumentCaptor<CreateUserRequest> captor = ArgumentCaptor.forClass(CreateUserRequest.class);
        verify(userService).createUser(captor.capture());
        assertThat(captor.getValue().getEmail()).isEqualTo("new@example.com");
    }

    @Test
    void register_duplicateEmail_hidesAddress() {
        CreateUserRequest request = new CreateUserRequest();
        request.setEmail("dup@example.com");
        request.setPassword("Password1");
        request.setFullName("Test User");
        when(userService.createUser(any()))
                .thenThrow(new DuplicateResourceException("Email already exists: dup@example.com"));

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessageNotContaining("dup@example.com");
    }

    private LoginRequest loginRequest(String email) {
        LoginRequest request = new LoginRequest();
        request.setEmail(email);
        request.setPassword("Password1");
        return request;
    }

    @Test
    void login_success() {
        User user = User.builder().id(1L).email("a@b.com")
                .passwordHash("hashed").status(UserStatus.ACTIVE).build();
        when(userRepository.findByEmail("a@b.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("Password1", "hashed")).thenReturn(true);
        when(userMapper.toResponse(user))
                .thenReturn(UserResponse.builder().id(1L).email("a@b.com").build());
        when(jwtTokenProvider.generateAccessToken(1L)).thenReturn("test-token");
        when(jwtTokenProvider.getExpiresInSeconds()).thenReturn(900L);

        LoginResponse result = authService.login(loginRequest("  A@B.com "));

        assertThat(result.getAccessToken()).isEqualTo("test-token");
        assertThat(result.getTokenType()).isEqualTo("Bearer");
        assertThat(result.getExpiresIn()).isEqualTo(900L);
        assertThat(result.getUser().getEmail()).isEqualTo("a@b.com");
        verify(userRepository).findByEmail("a@b.com");
    }

    @Test
    void login_wrongPassword_throwsGeneric() {
        User user = User.builder().id(1L).email("a@b.com")
                .passwordHash("hashed").status(UserStatus.ACTIVE).build();
        when(userRepository.findByEmail("a@b.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("Password1", "hashed")).thenReturn(false);

        assertThatThrownBy(() -> authService.login(loginRequest("a@b.com")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Invalid email or password");
    }

    @Test
    void login_emailNotFound_throwsGeneric() {
        when(userRepository.findByEmail("missing@b.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login(loginRequest("missing@b.com")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Invalid email or password");
    }

    @Test
    void login_inactiveAccount_throws() {
        User user = User.builder().id(1L).email("a@b.com")
                .passwordHash("hashed").status(UserStatus.INACTIVE).build();
        when(userRepository.findByEmail("a@b.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("Password1", "hashed")).thenReturn(true);

        assertThatThrownBy(() -> authService.login(loginRequest("a@b.com")))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void login_normalizesEmail_independentOfDefaultLocale() {
        Locale previous = Locale.getDefault();
        Locale.setDefault(new Locale("tr", "TR"));
        try {
            User user = User.builder().id(1L).email("pilot@x.com")
                    .passwordHash("hashed").status(UserStatus.ACTIVE).build();
            when(userRepository.findByEmail("pilot@x.com")).thenReturn(Optional.of(user));
            when(passwordEncoder.matches("Password1", "hashed")).thenReturn(true);
            when(userMapper.toResponse(user))
                    .thenReturn(UserResponse.builder().id(1L).email("pilot@x.com").build());
            when(jwtTokenProvider.generateAccessToken(1L)).thenReturn("test-token");
            when(jwtTokenProvider.getExpiresInSeconds()).thenReturn(900L);

            authService.login(loginRequest("  PILOT@X.COM "));

            verify(userRepository).findByEmail("pilot@x.com");
        } finally {
            Locale.setDefault(previous);
        }
    }
}
