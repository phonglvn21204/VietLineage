package com.company.project.module.auth.service.impl;

import com.company.project.common.exception.UnauthorizedException;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Google's signature/audience verification is the mocked boundary; local claim checks stay real. */
class GoogleIdentityBoundaryTest {

    private final GoogleIdTokenVerifier googleLibrary = mock(GoogleIdTokenVerifier.class);
    private final GoogleIdTokenVerifierAdapter adapter =
            new GoogleIdTokenVerifierAdapter(googleLibrary);

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidTokenInputs")
    void invalidTokenInputIsRejectedBeforeCallingGoogle(String scenario, String token) {
        assertThatThrownBy(() -> adapter.verify(token))
                .as(scenario)
                .isInstanceOfSatisfying(UnauthorizedException.class, error ->
                        assertThat(error.getHttpStatus()).isEqualTo(HttpStatus.UNAUTHORIZED))
                .hasMessage("Invalid Google ID token");
        verifyNoInteractions(googleLibrary);
    }

    private static Stream<Arguments> invalidTokenInputs() {
        return Stream.of(
                Arguments.of("missing token", null),
                Arguments.of("blank token", " \t "),
                Arguments.of("token exceeds 8192 characters", "x".repeat(8193)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidIdentityClaims")
    void verifiedTokenStillNeedsCompleteBoundedIdentityClaims(
            String scenario, String subject, String email) throws Exception {
        verifiedPayload(subject, email);

        assertThatThrownBy(() -> adapter.verify("verified-by-library"))
                .as(scenario)
                .isInstanceOfSatisfying(UnauthorizedException.class, error ->
                        assertThat(error.getHttpStatus()).isEqualTo(HttpStatus.UNAUTHORIZED))
                .hasMessage("Invalid Google ID token");
        verify(googleLibrary).verify("verified-by-library");
    }

    private static Stream<Arguments> invalidIdentityClaims() {
        return Stream.of(
                Arguments.of("missing subject", null, "verified@example.test"),
                Arguments.of("subject exceeds 255 characters", "s".repeat(256), "verified@example.test"),
                Arguments.of("missing email", "google-subject", null),
                Arguments.of("blank email", "google-subject", " \t "),
                Arguments.of("email exceeds 255 characters", "google-subject", "a".repeat(244) + "@example.test"));
    }

    @Test
    void verifiedFlagDoesNotMakeAMalformedEmailAUsableLocalIdentity() throws Exception {
        verifiedPayload("google-subject", "user@other@example.test");

        assertThatThrownBy(() -> adapter.verify("verified-by-library"))
                .isInstanceOfSatisfying(UnauthorizedException.class, error ->
                        assertThat(error.getHttpStatus()).isEqualTo(HttpStatus.UNAUTHORIZED))
                .hasMessage("Invalid Google ID token");
        verify(googleLibrary).verify("verified-by-library");
    }

    private void verifiedPayload(String subject, String email) throws Exception {
        GoogleIdToken.Payload payload = new GoogleIdToken.Payload();
        payload.set("sub", subject);
        payload.set("email", email);
        payload.set("email_verified", true);
        payload.set("name", "Synthetic Google Identity");
        GoogleIdToken token = mock(GoogleIdToken.class);
        when(token.getPayload()).thenReturn(payload);
        when(googleLibrary.verify("verified-by-library")).thenReturn(token);
    }
}
