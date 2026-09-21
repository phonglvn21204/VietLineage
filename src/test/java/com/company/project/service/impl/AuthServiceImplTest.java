package com.company.project.service.impl;

import com.company.project.dto.request.CreateUserRequest;
import com.company.project.dto.request.LoginRequest;
import com.company.project.dto.request.RefreshRequest;
import com.company.project.dto.response.LoginResponse;
import com.company.project.dto.response.RefreshResponse;
import com.company.project.dto.response.UserResponse;
import com.company.project.entity.RefreshToken;
import com.company.project.entity.User;
import com.company.project.entity.enums.UserStatus;
import com.company.project.exception.DuplicateResourceException;
import com.company.project.exception.UnauthorizedException;
import com.company.project.service.UserService;
import com.company.project.config.JwtTokenProvider;
import com.company.project.mapper.UserMapper;
import com.company.project.repository.RefreshTokenRepository;
import com.company.project.repository.UserRepository;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.MalformedJwtException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Date;
import java.util.Locale;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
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

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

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

    private Claims refreshClaims(String jti) {
        return refreshClaims(jti, new Date(System.currentTimeMillis() + 604800000L));
    }

    private Claims refreshClaims(String jti, Date expiration) {
        Claims claims = mock(Claims.class);
        when(claims.getId()).thenReturn(jti);
        when(claims.getExpiration()).thenReturn(expiration);
        return claims;
    }

    private void stubLoginRefreshStorage() {
        Claims stored = refreshClaims("jti-1");
        when(jwtTokenProvider.generateRefreshToken(1L)).thenReturn("test-refresh");
        when(jwtTokenProvider.parseToken("test-refresh")).thenReturn(stored);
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
        stubLoginRefreshStorage();

        LoginResponse result = authService.login(loginRequest("  A@B.com "));

        assertThat(result.getAccessToken()).isEqualTo("test-token");
        assertThat(result.getRefreshToken()).isEqualTo("test-refresh");
        assertThat(result.getRefreshToken()).isNotEqualTo(result.getAccessToken());
        assertThat(result.getTokenType()).isEqualTo("Bearer");
        assertThat(result.getExpiresIn()).isEqualTo(900L);
        assertThat(result.getUser().getEmail()).isEqualTo("a@b.com");
        verify(userRepository).findByEmail("a@b.com");
        ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(refreshTokenRepository).save(captor.capture());
        assertThat(captor.getValue().getTokenHash()).hasSize(64);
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
            stubLoginRefreshStorage();

            authService.login(loginRequest("  PILOT@X.COM "));

            verify(userRepository).findByEmail("pilot@x.com");
        } finally {
            Locale.setDefault(previous);
        }
    }

    private RefreshRequest refreshRequest(String token) {
        RefreshRequest request = new RefreshRequest();
        request.setRefreshToken(token);
        return request;
    }

    private Claims typeClaims(String type) {
        Claims claims = mock(Claims.class);
        when(claims.get("type", String.class)).thenReturn(type);
        return claims;
    }
    @Test
    void refresh_success_rotatesTokens() {
        User user = User.builder().id(1L).email("a@b.com").status(UserStatus.ACTIVE).build();
        RefreshToken stored = RefreshToken.builder().id(10L).user(user)
                .tokenHash("old-hash").jti("jti-1")
                .expiresAt(java.time.Instant.now().plusSeconds(3600)).build();
        Claims parsed = typeClaims("REFRESH");
        Claims renewed = refreshClaims("jti-2");
        when(jwtTokenProvider.parseToken("old-refresh")).thenReturn(parsed);
        when(refreshTokenRepository.findByTokenHash(any())).thenReturn(Optional.of(stored));
        when(jwtTokenProvider.generateAccessToken(1L)).thenReturn("new-access");
        when(jwtTokenProvider.generateRefreshToken(1L)).thenReturn("new-refresh");
        when(jwtTokenProvider.parseToken("new-refresh")).thenReturn(renewed);
        when(jwtTokenProvider.getExpiresInSeconds()).thenReturn(900L);

        RefreshResponse result = authService.refresh(refreshRequest("old-refresh"));

        assertThat(result.getAccessToken()).isEqualTo("new-access");
        assertThat(result.getRefreshToken()).isEqualTo("new-refresh");
        assertThat(result.getTokenType()).isEqualTo("Bearer");
        assertThat(result.getExpiresIn()).isEqualTo(900L);
        assertThat(stored.getRevokedAt()).isNotNull();
        verify(refreshTokenRepository).save(stored);
    }

    @Test
    void refresh_revokedToken_rejected() {
        User user = User.builder().id(1L).email("a@b.com").status(UserStatus.ACTIVE).build();
        RefreshToken stored = RefreshToken.builder().id(10L).user(user)
                .tokenHash("old-hash").jti("jti-1")
                .expiresAt(java.time.Instant.now().plusSeconds(3600))
                .revokedAt(java.time.Instant.now()).build();
        Claims parsed = typeClaims("REFRESH");
        when(jwtTokenProvider.parseToken("old-refresh")).thenReturn(parsed);
        when(refreshTokenRepository.findByTokenHash(any())).thenReturn(Optional.of(stored));

        assertThatThrownBy(() -> authService.refresh(refreshRequest("old-refresh")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Invalid refresh token");
    }

    @Test
    void refresh_unknownToken_rejected() {
        Claims parsed = typeClaims("REFRESH");
        when(jwtTokenProvider.parseToken("ghost")).thenReturn(parsed);
        when(refreshTokenRepository.findByTokenHash(any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.refresh(refreshRequest("ghost")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Invalid refresh token");
    }

    @Test
    void refresh_accessTokenType_rejected() {
        Claims parsed = typeClaims("ACCESS");
        when(jwtTokenProvider.parseToken("access-token")).thenReturn(parsed);

        assertThatThrownBy(() -> authService.refresh(refreshRequest("access-token")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Invalid refresh token");
        verifyNoInteractions(refreshTokenRepository);
    }

    @Test
    void refresh_expiredJwt_rejected() {
        when(jwtTokenProvider.parseToken("expired"))
                .thenThrow(new ExpiredJwtException(null, null, "expired"));

        assertThatThrownBy(() -> authService.refresh(refreshRequest("expired")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Invalid refresh token");
    }

    @Test
    void refresh_tamperedSignature_rejected() {
        when(jwtTokenProvider.parseToken("tampered"))
                .thenThrow(new MalformedJwtException("tampered"));

        assertThatThrownBy(() -> authService.refresh(refreshRequest("tampered")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Invalid refresh token");
    }

    @Test
    void refresh_blankToken_rejected() {
        assertThatThrownBy(() -> authService.refresh(refreshRequest("  ")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Invalid refresh token");
        verifyNoInteractions(jwtTokenProvider, refreshTokenRepository);
    }

    @Test
    void logout_success_revokesRow() {
        User user = User.builder().id(1L).email("a@b.com").status(UserStatus.ACTIVE).build();
        RefreshToken stored = RefreshToken.builder().id(10L).user(user)
                .tokenHash("old-hash").jti("jti-1")
                .expiresAt(java.time.Instant.now().plusSeconds(3600)).build();
        Claims parsed = typeClaims("REFRESH");
        when(jwtTokenProvider.parseToken("old-refresh")).thenReturn(parsed);
        when(refreshTokenRepository.findByTokenHash(any())).thenReturn(Optional.of(stored));

        authService.logout(refreshRequest("old-refresh"));

        assertThat(stored.getRevokedAt()).isNotNull();
        verify(refreshTokenRepository).save(stored);
    }

    @Test
    void logout_accessTokenType_rejected() {
        Claims parsed = typeClaims("ACCESS");
        when(jwtTokenProvider.parseToken("access-token")).thenReturn(parsed);

        assertThatThrownBy(() -> authService.logout(refreshRequest("access-token")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Invalid refresh token");
        verifyNoInteractions(refreshTokenRepository);
    }

    @Test
    void logout_tamperedSignature_rejected() {
        when(jwtTokenProvider.parseToken("tampered"))
                .thenThrow(new MalformedJwtException("tampered"));

        assertThatThrownBy(() -> authService.logout(refreshRequest("tampered")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Invalid refresh token");
    }

    @Test
    void logout_unknownToken_rejected() {
        Claims parsed = typeClaims("REFRESH");
        when(jwtTokenProvider.parseToken("ghost")).thenReturn(parsed);
        when(refreshTokenRepository.findByTokenHash(any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.logout(refreshRequest("ghost")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Invalid refresh token");
    }

    @Test
    void logout_revokedToken_rejected() {
        User user = User.builder().id(1L).email("a@b.com").status(UserStatus.ACTIVE).build();
        RefreshToken stored = RefreshToken.builder().id(10L).user(user)
                .tokenHash("old-hash").jti("jti-1")
                .expiresAt(java.time.Instant.now().plusSeconds(3600))
                .revokedAt(java.time.Instant.now()).build();
        Claims parsed = typeClaims("REFRESH");
        when(jwtTokenProvider.parseToken("old-refresh")).thenReturn(parsed);
        when(refreshTokenRepository.findByTokenHash(any())).thenReturn(Optional.of(stored));

        assertThatThrownBy(() -> authService.logout(refreshRequest("old-refresh")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Invalid refresh token");
    }
}
