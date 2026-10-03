package com.company.project.module.auth.service.impl;

import com.company.project.common.exception.ServiceUnavailableException;
import com.company.project.common.exception.UnauthorizedException;
import com.company.project.module.auth.service.GoogleIdentity;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import java.io.IOException;
import java.security.GeneralSecurityException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Adapter claim/error tests; Google's library owns cryptographic verification. */
class GoogleIdTokenVerifierAdapterTest {

    private final GoogleIdTokenVerifier googleLibrary = mock(GoogleIdTokenVerifier.class);
    private final GoogleIdTokenVerifierAdapter adapter =
            new GoogleIdTokenVerifierAdapter(googleLibrary);

    private void verifiedPayload(String tokenValue, String subject, String email, boolean verified)
            throws Exception {
        GoogleIdToken token = mock(GoogleIdToken.class);
        GoogleIdToken.Payload payload = new GoogleIdToken.Payload();
        payload.set("sub", subject);
        payload.set("email", email);
        payload.set("email_verified", verified);
        payload.set("name", "Google User");
        when(token.getPayload()).thenReturn(payload);
        when(googleLibrary.verify(tokenValue)).thenReturn(token);
    }

    @Test
    void validClaims_returnNormalizedIdentity() throws Exception {
        verifiedPayload("valid", "google-sub-1", "  User@Gmail.com  ", true);
        GoogleIdentity identity = adapter.verify("valid");
        assertThat(identity.subject()).isEqualTo("google-sub-1");
        assertThat(identity.email()).isEqualTo("user@gmail.com");
        assertThat(identity.fullName()).isEqualTo("Google User");
    }

    @Test
    void nullTokenFromGoogleLibrary_isUnauthorized() throws Exception {
        when(googleLibrary.verify("bad")).thenReturn(null);
        assertThatThrownBy(() -> adapter.verify("bad"))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void unverifiedEmail_isUnauthorized() throws Exception {
        verifiedPayload("unverified", "google-sub-2", "u@gmail.com", false);
        assertThatThrownBy(() -> adapter.verify("unverified"))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void missingSubject_isUnauthorized() throws Exception {
        verifiedPayload("no-sub", "", "u@gmail.com", true);
        assertThatThrownBy(() -> adapter.verify("no-sub"))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void signatureValidationFailure_isUnauthorized() throws Exception {
        when(googleLibrary.verify("bad-signature"))
                .thenThrow(new GeneralSecurityException("invalid signature"));
        assertThatThrownBy(() -> adapter.verify("bad-signature"))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void keyFetchFailure_isServiceUnavailable() throws Exception {
        when(googleLibrary.verify("network"))
                .thenThrow(new IOException("key fetch unavailable"));
        assertThatThrownBy(() -> adapter.verify("network"))
                .isInstanceOf(ServiceUnavailableException.class);
    }
}

