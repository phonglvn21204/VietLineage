package com.company.project.module.auth.service.impl;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.common.exception.BadRequestException;
import com.company.project.common.exception.DuplicateResourceException;
import com.company.project.common.exception.UnauthorizedException;
import com.company.project.common.security.JwtTokenProvider;
import com.company.project.common.service.mail.MailService;
import com.company.project.module.auth.dto.request.ChangePasswordRequest;
import com.company.project.module.auth.dto.request.LoginRequest;
import com.company.project.module.auth.dto.request.RefreshRequest;
import com.company.project.module.auth.dto.request.ResetPasswordRequest;
import com.company.project.module.auth.dto.request.VerifyEmailRequest;
import com.company.project.module.auth.dto.request.VerifyResetOtpRequest;
import com.company.project.module.auth.dto.response.LoginResponse;
import com.company.project.module.auth.dto.response.RefreshResponse;
import com.company.project.module.auth.dto.response.VerifyResetOtpResponse;
import com.company.project.module.auth.entity.EmailVerificationOtp;
import com.company.project.module.auth.entity.PasswordResetOtp;
import com.company.project.module.auth.entity.PasswordResetToken;
import com.company.project.module.auth.entity.RefreshToken;
import com.company.project.module.auth.repository.PasswordResetOtpRepository;
import com.company.project.module.auth.repository.PasswordResetTokenRepository;
import com.company.project.module.auth.repository.RefreshTokenRepository;
import com.company.project.module.user.dto.request.CreateUserRequest;
import com.company.project.module.user.dto.response.UserResponse;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.user.mapper.UserMapper;
import com.company.project.module.user.repository.UserRepository;
import com.company.project.module.user.service.UserService;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.MalformedJwtException;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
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

    @Mock
    private PasswordResetOtpRepository otpRepository;

    @Mock
    private PasswordResetTokenRepository resetTokenRepository;

    @Mock
    private MailService mailService;

    @Mock
    private com.company.project.module.auth.service.ForgotPasswordRateLimiter forgotPasswordRateLimiter;

    @Mock
    private com.company.project.module.auth.service.MailQueueOutageGuard mailQueueOutageGuard;

    @Mock
    private com.company.project.module.auth.service.OtpHashService otpHashService;

    @Mock
    private com.company.project.module.auth.repository.EmailVerificationOtpRepository verificationOtpRepository;

    @Mock
    private com.company.project.module.auth.service.EmailVerificationRateLimiter verificationRateLimiter;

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
                .passwordHash("hashed").status(UserStatus.ACTIVE).emailVerified(true).build();
        when(userRepository.existsByEmail("a@b.com")).thenReturn(true);
        when(userRepository.findByEmailAndStatus("a@b.com", UserStatus.ACTIVE))
                .thenReturn(Optional.of(user));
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
        verify(userRepository).findByEmailAndStatus("a@b.com", UserStatus.ACTIVE);
        ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(refreshTokenRepository).save(captor.capture());
        assertThat(captor.getValue().getTokenHash()).hasSize(64);
    }

    @Test
    void login_wrongPassword_throwsGeneric() {
        User user = User.builder().id(1L).email("a@b.com")
                .passwordHash("hashed").status(UserStatus.ACTIVE).build();
        when(userRepository.existsByEmail("a@b.com")).thenReturn(true);
        when(userRepository.findByEmailAndStatus("a@b.com", UserStatus.ACTIVE))
                .thenReturn(Optional.of(user));
        when(passwordEncoder.matches("Password1", "hashed")).thenReturn(false);

        assertThatThrownBy(() -> authService.login(loginRequest("a@b.com")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Invalid email or password");
    }

    @Test
    void login_emailNotFound_throwsGeneric() {
        when(userRepository.existsByEmail("missing@b.com")).thenReturn(false);

        assertThatThrownBy(() -> authService.login(loginRequest("missing@b.com")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Invalid email or password");
    }

    @Test
    void login_inactiveAccount_throws() {
        when(userRepository.existsByEmail("a@b.com")).thenReturn(true);
        when(userRepository.findByEmailAndStatus("a@b.com", UserStatus.ACTIVE))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login(loginRequest("a@b.com")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Account is not active");
    }

    @Test
    void login_normalizesEmail_independentOfDefaultLocale() {
        Locale previous = Locale.getDefault();
        Locale.setDefault(new Locale("tr", "TR"));
        try {
            User user = User.builder().id(1L).email("pilot@x.com")
                    .passwordHash("hashed").status(UserStatus.ACTIVE).emailVerified(true).build();
            when(userRepository.existsByEmail("pilot@x.com")).thenReturn(true);
            when(userRepository.findByEmailAndStatus("pilot@x.com", UserStatus.ACTIVE))
                    .thenReturn(Optional.of(user));
            when(passwordEncoder.matches("Password1", "hashed")).thenReturn(true);
            when(userMapper.toResponse(user))
                    .thenReturn(UserResponse.builder().id(1L).email("pilot@x.com").build());
            when(jwtTokenProvider.generateAccessToken(1L)).thenReturn("test-token");
            when(jwtTokenProvider.getExpiresInSeconds()).thenReturn(900L);
            stubLoginRefreshStorage();

            authService.login(loginRequest("  PILOT@X.COM "));

            verify(userRepository).findByEmailAndStatus("pilot@x.com", UserStatus.ACTIVE);
        } finally {
            Locale.setDefault(previous);
        }
    }

    @Test
    void login_unverified_correctPassword_403WithoutFamily() {
        User user = User.builder().id(1L).email("a@b.com")
                .passwordHash("hashed").status(UserStatus.ACTIVE).emailVerified(false).build();
        when(userRepository.existsByEmail("a@b.com")).thenReturn(true);
        when(userRepository.findByEmailAndStatus("a@b.com", UserStatus.ACTIVE))
                .thenReturn(Optional.of(user));
        when(passwordEncoder.matches("Password1", "hashed")).thenReturn(true);

        assertThatThrownBy(() -> authService.login(loginRequest("a@b.com")))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Email verification required");
        verify(refreshTokenRepository, never()).save(any());
    }

    @Test
    void login_unverified_wrongPassword_generic401() {
        User user = User.builder().id(1L).email("a@b.com")
                .passwordHash("hashed").status(UserStatus.ACTIVE).emailVerified(false).build();
        when(userRepository.existsByEmail("a@b.com")).thenReturn(true);
        when(userRepository.findByEmailAndStatus("a@b.com", UserStatus.ACTIVE))
                .thenReturn(Optional.of(user));
        when(passwordEncoder.matches("Password1", "hashed")).thenReturn(false);

        assertThatThrownBy(() -> authService.login(loginRequest("a@b.com")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Invalid email or password");
    }

    @Test
    void register_sendsVerificationMail() {
        CreateUserRequest request = new CreateUserRequest();
        request.setEmail("new@example.com");
        request.setPassword("Password1");
        request.setFullName("Test User");
        when(userService.createUser(any()))
                .thenReturn(UserResponse.builder().id(7L).email("new@example.com").build());
        User user = User.builder().id(7L).email("new@example.com")
                .status(UserStatus.ACTIVE).build();
        when(userRepository.getReferenceById(7L)).thenReturn(user);
        when(otpHashService.hash(anyString(), anyString())).thenReturn("a".repeat(64));

        UserResponse result = authService.register(request);

        assertThat(result.getEmail()).isEqualTo("new@example.com");
        ArgumentCaptor<String> otpCaptor = ArgumentCaptor.forClass(String.class);
        verify(mailService).sendEmailVerificationOtp(eq("new@example.com"), otpCaptor.capture());
        assertThat(otpCaptor.getValue()).matches("[0-9]{6}");
        ArgumentCaptor<EmailVerificationOtp> rowCaptor =
                ArgumentCaptor.forClass(EmailVerificationOtp.class);
        verify(verificationOtpRepository).save(rowCaptor.capture());
        assertThat(rowCaptor.getValue().getOtpHash()).hasSize(64);
    }

    @Test
    void verifyEmail_success_setsVerifiedAndConsumes() {
        User user = User.builder().id(1L).email("a@b.com")
                .status(UserStatus.ACTIVE).emailVerified(false).build();
        EmailVerificationOtp row = EmailVerificationOtp.builder().id(9L).user(user)
                .otpHash("peppered-hash")
                .expiresAt(java.time.Instant.now().plusSeconds(300)).build();
        when(userRepository.findIdByEmail("a@b.com")).thenReturn(Optional.of(1L));
        when(verificationOtpRepository.findFirstByUserIdAndUsedAtIsNullOrderByIdDesc(1L))
                .thenReturn(Optional.of(row));
        when(otpHashService.matches("EMAIL_VERIFY", "123456", "peppered-hash")).thenReturn(true);
        when(userRepository.findByIdAndStatus(1L, UserStatus.ACTIVE))
                .thenReturn(Optional.of(user));

        VerifyEmailRequest verify = new VerifyEmailRequest();
        verify.setEmail("a@b.com");
        verify.setOtp("123456");
        authService.verifyEmail(verify);

        assertThat(user.isEmailVerified()).isTrue();
        assertThat(row.getUsedAt()).isNotNull();
        verify(userRepository).save(user);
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

    private Claims refreshTypeClaims() {
        Claims claims = typeClaims("REFRESH");
        when(claims.getSubject()).thenReturn("1");
        return claims;
    }

    private void stubActiveUserForUpdate(User user) {
        when(userRepository.findByIdAndStatus(1L, UserStatus.ACTIVE))
                .thenReturn(Optional.of(user));
    }
    @Test
    void refresh_success_rotatesTokens() {
        User user = User.builder().id(1L).email("a@b.com").status(UserStatus.ACTIVE).build();
        RefreshToken stored = RefreshToken.builder().id(10L).user(user)
                .tokenHash("old-hash").jti("jti-1").familyId("fam-1")
                .expiresAt(java.time.Instant.now().plusSeconds(3600)).build();
        Claims parsed = refreshTypeClaims();
        Claims renewed = refreshClaims("jti-2");
        when(jwtTokenProvider.parseToken("old-refresh")).thenReturn(parsed);
        stubActiveUserForUpdate(user);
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
        Claims parsed = refreshTypeClaims();
        when(jwtTokenProvider.parseToken("old-refresh")).thenReturn(parsed);
        stubActiveUserForUpdate(user);
        when(refreshTokenRepository.findByTokenHash(any())).thenReturn(Optional.of(stored));

        assertThatThrownBy(() -> authService.refresh(refreshRequest("old-refresh")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Invalid refresh token");
    }

    @Test
    void refresh_rotatedToken_reuse_revokesFamily() {
        User user = User.builder().id(1L).email("a@b.com").status(UserStatus.ACTIVE).build();
        RefreshToken rotated = RefreshToken.builder().id(10L).user(user)
                .tokenHash("old-hash").jti("jti-1").familyId("fam-1")
                .expiresAt(java.time.Instant.now().plusSeconds(3600))
                .revokedAt(java.time.Instant.now().minusSeconds(60))
                .replacedByTokenHash("new-hash").build();
        RefreshToken live = RefreshToken.builder().id(11L).user(user)
                .tokenHash("new-hash").jti("jti-2").familyId("fam-1")
                .expiresAt(java.time.Instant.now().plusSeconds(3600)).build();
        Claims parsed = refreshTypeClaims();
        when(jwtTokenProvider.parseToken("old-refresh")).thenReturn(parsed);
        stubActiveUserForUpdate(user);
        when(refreshTokenRepository.findByTokenHash(any())).thenReturn(Optional.of(rotated));
        when(refreshTokenRepository.findByFamilyId("fam-1"))
                .thenReturn(new ArrayList<>(List.of(rotated, live)));

        assertThatThrownBy(() -> authService.refresh(refreshRequest("old-refresh")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Invalid refresh token");
        assertThat(live.getRevokedAt()).isNotNull();
        verify(refreshTokenRepository).saveAll(any());
    }

    @Test
    void refresh_revokedWithoutSuccessor_noFamilyKill() {
        User user = User.builder().id(1L).email("a@b.com").status(UserStatus.ACTIVE).build();
        RefreshToken stored = RefreshToken.builder().id(10L).user(user)
                .tokenHash("old-hash").jti("jti-1").familyId("fam-1")
                .expiresAt(java.time.Instant.now().plusSeconds(3600))
                .revokedAt(java.time.Instant.now()).build();
        Claims parsed = refreshTypeClaims();
        when(jwtTokenProvider.parseToken("old-refresh")).thenReturn(parsed);
        stubActiveUserForUpdate(user);
        when(refreshTokenRepository.findByTokenHash(any())).thenReturn(Optional.of(stored));

        assertThatThrownBy(() -> authService.refresh(refreshRequest("old-refresh")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Invalid refresh token");
        verify(refreshTokenRepository, never()).saveAll(any());
        verify(refreshTokenRepository, never()).findByFamilyId(any());
    }

    @Test
    void login_assignsFreshFamilyId() {
        User user = User.builder().id(1L).email("a@b.com")
                .passwordHash("hashed").status(UserStatus.ACTIVE).emailVerified(true).build();
        when(userRepository.existsByEmail("a@b.com")).thenReturn(true);
        when(userRepository.findByEmailAndStatus("a@b.com", UserStatus.ACTIVE))
                .thenReturn(Optional.of(user));
        when(passwordEncoder.matches("Password1", "hashed")).thenReturn(true);
        when(userMapper.toResponse(user))
                .thenReturn(UserResponse.builder().id(1L).email("a@b.com").build());
        when(jwtTokenProvider.generateAccessToken(1L)).thenReturn("test-token");
        when(jwtTokenProvider.generateRefreshToken(1L)).thenReturn("test-refresh");
        Claims stored = refreshClaims("jti-1");
        when(jwtTokenProvider.parseToken("test-refresh")).thenReturn(stored);
        when(jwtTokenProvider.getExpiresInSeconds()).thenReturn(900L);

        authService.login(loginRequest("a@b.com"));

        ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(refreshTokenRepository).save(captor.capture());
        assertThat(captor.getValue().getFamilyId()).isNotBlank();
    }

    @Test
    void refresh_unknownToken_rejected() {
        User user = User.builder().id(1L).email("a@b.com").status(UserStatus.ACTIVE).build();
        Claims parsed = refreshTypeClaims();
        when(jwtTokenProvider.parseToken("ghost")).thenReturn(parsed);
        stubActiveUserForUpdate(user);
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

    private ChangePasswordRequest changePasswordRequest(String current, String next) {
        ChangePasswordRequest request = new ChangePasswordRequest();
        request.setCurrentPassword(current);
        request.setNewPassword(next);
        return request;
    }

    @Test
    void changePassword_success_updatesHashAndRevokesActiveOnly() {
        User user = User.builder().id(1L).email("a@b.com")
                .passwordHash("old-hash").status(UserStatus.ACTIVE).build();
        RefreshToken active = RefreshToken.builder().id(10L).user(user)
                .tokenHash("h1").jti("jti-1")
                .expiresAt(java.time.Instant.now().plusSeconds(3600)).build();
        RefreshToken alreadyRevoked = RefreshToken.builder().id(11L).user(user)
                .tokenHash("h2").jti("jti-2")
                .expiresAt(java.time.Instant.now().plusSeconds(3600))
                .revokedAt(java.time.Instant.now().minusSeconds(60)).build();
        stubActiveUserForUpdate(user);
        when(passwordEncoder.matches("Password1", "old-hash")).thenReturn(true);
        when(passwordEncoder.encode("Password2")).thenReturn("new-hash");
        when(refreshTokenRepository.findByUserId(1L))
                .thenReturn(new java.util.ArrayList<>(List.of(active, alreadyRevoked)));

        authService.changePassword(1L, changePasswordRequest("Password1", "Password2"));

        assertThat(user.getPasswordHash()).isEqualTo("new-hash");
        assertThat(user.getPasswordChangedAt()).isNotNull();
        assertThat(active.getRevokedAt()).isNotNull();
        verify(refreshTokenRepository).saveAll(any());
    }

    @Test
    void changePassword_wrongCurrent_rejected() {
        User user = User.builder().id(1L).email("a@b.com")
                .passwordHash("old-hash").status(UserStatus.ACTIVE).build();
        stubActiveUserForUpdate(user);
        when(passwordEncoder.matches("Wrong1abc", "old-hash")).thenReturn(false);

        assertThatThrownBy(() -> authService.changePassword(1L, changePasswordRequest("Wrong1abc", "Password2")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Invalid current password");
    }

    @Test
    void changePassword_samePassword_rejected() {
        User user = User.builder().id(1L).email("a@b.com")
                .passwordHash("old-hash").status(UserStatus.ACTIVE).build();
        stubActiveUserForUpdate(user);
        when(passwordEncoder.matches("Password1", "old-hash")).thenReturn(true);

        assertThatThrownBy(() -> authService.changePassword(1L, changePasswordRequest("Password1", "Password1")))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("New password must be different from current password");
    }

    @Test
    void changePassword_inactiveUser_rejected() {
        when(userRepository.findByIdAndStatus(1L, UserStatus.ACTIVE))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.changePassword(1L, changePasswordRequest("Password1", "Password2")))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void verifyResetOtp_scalarIdLookupKeepsLockedUserFresh() {
        User user = User.builder().id(1L).email("vf@b.com").passwordHash("h1")
                .status(UserStatus.ACTIVE)
                .passwordChangedAt(java.time.Instant.parse("2026-01-02T03:04:05Z"))
                .build();
        PasswordResetOtp row = PasswordResetOtp.builder().id(5L).user(user)
                .otpHash("hash").expiresAt(java.time.Instant.now().plusSeconds(300))
                .build();
        when(userRepository.findIdByEmail("vf@b.com")).thenReturn(Optional.of(1L));
        when(otpRepository.findFirstByUserIdAndUsedAtIsNullOrderByIdDesc(1L))
                .thenReturn(Optional.of(row));
        when(otpHashService.matches("123456", "hash")).thenReturn(true);
        stubActiveUserForUpdate(user);

        VerifyResetOtpResponse response =
                authService.verifyResetOtp(verifyRequest("vf@b.com", "123456"));

        assertThat(response.getResetToken()).isNotBlank();
        assertThat(response.getPasswordChangedAt())
                .isEqualTo(java.time.Instant.parse("2026-01-02T03:04:05Z"));
        assertThat(row.isUsed()).isTrue();
        // Structurally stale-free: no entity-loading finder ran by email before
        // the locked read (that would have answered from a stale PC copy).
        verify(userRepository, never()).findByEmail(any());
        verify(userRepository).findByIdAndStatus(1L, UserStatus.ACTIVE);
    }

    @Test
    void verifyResetOtp_inactiveAccount_401WithoutConsumingCode() {
        User user = User.builder().id(1L).email("vf@b.com").passwordHash("h1")
                .status(UserStatus.ACTIVE).build();
        PasswordResetOtp row = PasswordResetOtp.builder().id(5L).user(user)
                .otpHash("hash").expiresAt(java.time.Instant.now().plusSeconds(300))
                .build();
        when(userRepository.findIdByEmail("vf@b.com")).thenReturn(Optional.of(1L));
        when(otpRepository.findFirstByUserIdAndUsedAtIsNullOrderByIdDesc(1L))
                .thenReturn(Optional.of(row));
        when(otpHashService.matches("123456", "hash")).thenReturn(true);
        // Non-empty result would mean a fresh ACTIVE row; empty = not ACTIVE.
        when(userRepository.findByIdAndStatus(1L, UserStatus.ACTIVE))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.verifyResetOtp(verifyRequest("vf@b.com", "123456")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Account is not active");
        // Rejected before consumption: the code is still usable once ACTIVE.
        assertThat(row.isUsed()).isFalse();
    }

    @Test
    void resetPassword_sameAsCurrent_400WithoutSideEffects() {
        User user = User.builder().id(1L).email("rp@b.com").passwordHash("old-hash")
                .status(UserStatus.ACTIVE).build();
        PasswordResetToken stored = PasswordResetToken.builder().id(4L).user(user)
                .tokenHash("th").expiresAt(java.time.Instant.now().plusSeconds(600)).build();
        when(resetTokenRepository.findByTokenHash(any())).thenReturn(Optional.of(stored));
        stubActiveUserForUpdate(user);
        when(passwordEncoder.matches("Password1", "old-hash")).thenReturn(true);

        ResetPasswordRequest request = new ResetPasswordRequest();
        request.setResetToken("raw-token");
        request.setNewPassword("Password1");

        assertThatThrownBy(() -> authService.resetPassword(request))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("New password must be different from current password");

        assertThat(user.getPasswordHash()).isEqualTo("old-hash");
        assertThat(user.getPasswordChangedAt()).isNull();
        assertThat(stored.isUsed()).isFalse();
        verify(passwordEncoder, never()).encode(any());
        verifyNoInteractions(refreshTokenRepository);
    }

    @Test
    void resetPassword_success_stampsPasswordChangedAt() {
        User user = User.builder().id(1L).email("rp@b.com").passwordHash("old-hash")
                .status(UserStatus.ACTIVE).build();
        PasswordResetToken stored = PasswordResetToken.builder().id(4L).user(user)
                .tokenHash("th").expiresAt(java.time.Instant.now().plusSeconds(600)).build();
        when(resetTokenRepository.findByTokenHash(any())).thenReturn(Optional.of(stored));
        stubActiveUserForUpdate(user);
        when(passwordEncoder.matches("Password2", "old-hash")).thenReturn(false);
        when(passwordEncoder.encode("Password2")).thenReturn("new-hash");
        when(refreshTokenRepository.findByUserId(1L)).thenReturn(new java.util.ArrayList<>());

        ResetPasswordRequest request = new ResetPasswordRequest();
        request.setResetToken("raw-token");
        request.setNewPassword("Password2");
        authService.resetPassword(request);

        assertThat(user.getPasswordHash()).isEqualTo("new-hash");
        assertThat(user.getPasswordChangedAt()).isNotNull();
        assertThat(stored.isUsed()).isTrue();
    }

    private VerifyResetOtpRequest verifyRequest(String email, String otp) {
        VerifyResetOtpRequest request = new VerifyResetOtpRequest();
        request.setEmail(email);
        request.setOtp(otp);
        return request;
    }
}

