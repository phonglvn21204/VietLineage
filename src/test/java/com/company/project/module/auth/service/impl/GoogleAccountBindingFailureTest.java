package com.company.project.module.auth.service.impl;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.common.exception.UnauthorizedException;
import com.company.project.common.security.JwtTokenProvider;
import com.company.project.module.auth.dto.request.GoogleLinkRequest;
import com.company.project.module.auth.dto.request.GoogleLoginRequest;
import com.company.project.module.auth.exception.GoogleAccountLinkException;
import com.company.project.module.auth.repository.RefreshTokenRepository;
import com.company.project.module.auth.service.GoogleIdTokenVerifierPort;
import com.company.project.module.auth.service.GoogleIdentity;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.user.mapper.UserMapper;
import com.company.project.module.user.repository.UserRepository;
import java.sql.SQLException;
import java.util.Optional;
import java.util.stream.Stream;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Service decisions with controlled persistence failures; not a native database race test. */
@ExtendWith(MockitoExtension.class)
class GoogleAccountBindingFailureTest {

    private static final String TOKEN = "synthetic-verified-token";
    private static final GoogleIdentity IDENTITY = new GoogleIdentity(
            "google-subject-batch3", "synthetic-google@example.test", "Google Name", null);

    @Mock
    private UserRepository users;

    @Mock
    private GoogleIdTokenVerifierPort google;

    @Mock
    private GoogleAccountProvisioningService provisioning;

    @Mock
    private PasswordEncoder passwords;

    @Mock
    private JwtTokenProvider tokens;

    @Mock
    private RefreshTokenRepository refreshTokens;

    @Mock
    private UserMapper userMapper;

    @InjectMocks
    private AuthServiceImpl auth;

    @Test
    void googleLoginRechecksSubjectOnTheLockedUserBeforeIssuingAnySession() {
        User locked = activeUser("different-google-subject", true);
        resolvedUser(locked);

        assertThatThrownBy(() -> auth.googleLogin(loginRequest()))
                .isInstanceOfSatisfying(UnauthorizedException.class, error ->
                        assertThat(error.getHttpStatus()).isEqualTo(HttpStatus.UNAUTHORIZED))
                .hasMessage("Invalid Google account");
        assertThat(locked.getGoogleSubject()).isEqualTo("different-google-subject");
        verify(users).findByIdAndStatus(41L, UserStatus.ACTIVE);
        verify(users, never()).saveAndFlush(any(User.class));
        verifyNoInteractions(provisioning, passwords, tokens, refreshTokens, userMapper);
    }

    @Test
    void googleLoginCannotIssueSessionForAnUnverifiedLockedLocalAccount() {
        User locked = activeUser(IDENTITY.subject(), false);
        resolvedUser(locked);

        assertThatThrownBy(() -> auth.googleLogin(loginRequest()))
                .isInstanceOfSatisfying(AccessDeniedException.class, error ->
                        assertThat(error.getHttpStatus()).isEqualTo(HttpStatus.FORBIDDEN))
                .hasMessage("Email verification required");
        assertThat(locked.isEmailVerified()).isFalse();
        verify(users, never()).saveAndFlush(any(User.class));
        verifyNoInteractions(provisioning, passwords, tokens, refreshTokens, userMapper);
    }

    @ParameterizedTest(name = "email collision = {0}")
    @ValueSource(booleans = {true, false})
    void unresolvedProvisioningFailureCannotBecomeAnAutomaticLogin(boolean emailCollision) {
        var failure = new DataIntegrityViolationException("Synthetic provisioning failure");
        when(google.verify(TOKEN)).thenReturn(IDENTITY);
        when(users.findIdByGoogleSubject(IDENTITY.subject())).thenReturn(Optional.empty());
        when(provisioning.findOrCreateId(IDENTITY)).thenThrow(failure);
        when(users.existsByEmail(IDENTITY.email())).thenReturn(emailCollision);

        if (emailCollision) {
            assertThatThrownBy(() -> auth.googleLogin(loginRequest()))
                    .isInstanceOfSatisfying(GoogleAccountLinkException.class, error -> {
                        assertThat(error.getErrorCode()).isEqualTo("GOOGLE_ACCOUNT_LINK_REQUIRED");
                        assertThat(error.getHttpStatus()).isEqualTo(HttpStatus.CONFLICT);
                    });
        } else {
            assertThatThrownBy(() -> auth.googleLogin(loginRequest())).isSameAs(failure);
        }
        verify(users, times(2)).findIdByGoogleSubject(IDENTITY.subject());
        verify(users, never()).findByIdAndStatus(anyLong(), eq(UserStatus.ACTIVE));
        verifyNoInteractions(passwords, tokens, refreshTokens, userMapper);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("bindingFailures")
    void failedGoogleBindingOnlyTranslatesTheKnownSubjectUniqueConstraint(
            String scenario, String sqlState, String constraint, boolean hibernateFailure,
            boolean expectedSubjectConflict) {
        Throwable cause = hibernateFailure
                ? new ConstraintViolationException("Synthetic constraint violation",
                        new SQLException("Synthetic SQL failure", sqlState), constraint)
                : new IllegalStateException("Synthetic unrelated persistence cause");
        var failure = new DataIntegrityViolationException("Synthetic binding failure", cause);
        User local = activeUser(null, true);
        when(google.verify(TOKEN)).thenReturn(IDENTITY);
        when(users.findByEmailAndStatus(IDENTITY.email(), UserStatus.ACTIVE))
                .thenReturn(Optional.of(local));
        when(passwords.matches("CurrentPass123!", "existing-hash")).thenReturn(true);
        when(users.findIdByGoogleSubject(IDENTITY.subject())).thenReturn(Optional.empty());
        when(users.saveAndFlush(local)).thenThrow(failure);
        GoogleLinkRequest request = new GoogleLinkRequest();
        request.setIdToken(TOKEN);
        request.setCurrentPassword("CurrentPass123!");

        if (expectedSubjectConflict) {
            assertThatThrownBy(() -> auth.linkGoogleAccount(request))
                    .as(scenario)
                    .isInstanceOfSatisfying(GoogleAccountLinkException.class, error -> {
                        assertThat(error.getErrorCode()).isEqualTo("GOOGLE_ACCOUNT_ALREADY_LINKED");
                        assertThat(error.getHttpStatus()).isEqualTo(HttpStatus.CONFLICT);
                    });
        } else {
            assertThatThrownBy(() -> auth.linkGoogleAccount(request)).as(scenario).isSameAs(failure);
        }
        verify(passwords).matches("CurrentPass123!", "existing-hash");
        verify(users).saveAndFlush(local);
        verifyNoInteractions(provisioning, tokens, refreshTokens, userMapper);
    }

    private static Stream<Arguments> bindingFailures() {
        return Stream.of(
                Arguments.of("known subject unique violation", "23505",
                        "public.\"UK_USERS_GOOGLE_SUBJECT_INDEX_A\"", true, true),
                Arguments.of("another unique constraint", "23505", "uk_users_email", true, false),
                Arguments.of("matching name but non-unique SQL state", "23503",
                        "uk_users_google_subject", true, false),
                Arguments.of("unnamed unique constraint", "23505", null, true, false),
                Arguments.of("unrelated persistence cause", null, null, false, false));
    }

    private void resolvedUser(User user) {
        when(google.verify(TOKEN)).thenReturn(IDENTITY);
        when(users.findIdByGoogleSubject(IDENTITY.subject())).thenReturn(Optional.of(41L));
        when(users.findByIdAndStatus(41L, UserStatus.ACTIVE)).thenReturn(Optional.of(user));
    }

    private User activeUser(String subject, boolean emailVerified) {
        return User.builder().id(41L).email(IDENTITY.email()).fullName("Existing local name")
                .passwordHash("existing-hash").googleSubject(subject)
                .status(UserStatus.ACTIVE).emailVerified(emailVerified).build();
    }

    private GoogleLoginRequest loginRequest() {
        GoogleLoginRequest request = new GoogleLoginRequest();
        request.setIdToken(TOKEN);
        return request;
    }
}
