package com.company.project.module.auth.service.impl;

import com.company.project.common.exception.ServiceUnavailableException;
import com.company.project.common.exception.UnauthorizedException;
import com.company.project.module.auth.service.GoogleIdTokenVerifierPort;
import com.company.project.module.auth.service.GoogleIdentity;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.List;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class GoogleIdTokenVerifierAdapter implements GoogleIdTokenVerifierPort {

    private final GoogleIdTokenVerifier verifier;

    @Autowired
    public GoogleIdTokenVerifierAdapter(@Value("${app.google.client-id:}") String clientId) {
        this.verifier = clientId == null || clientId.isBlank() ? null
                : new GoogleIdTokenVerifier.Builder(
                        new NetHttpTransport(), GsonFactory.getDefaultInstance())
                        .setAudience(List.of(clientId.trim()))
                        .build();
    }

    /** Package-private seam for isolated verifier adapter tests. */
    GoogleIdTokenVerifierAdapter(GoogleIdTokenVerifier verifier) {
        this.verifier = verifier;
    }

    @Override
    public GoogleIdentity verify(String idToken) {
        if (verifier == null) {
            throw new ServiceUnavailableException("Google login is not configured");
        }
        if (idToken == null || idToken.isBlank() || idToken.length() > 8192) {
            throw new UnauthorizedException("Invalid Google ID token");
        }
        final GoogleIdToken token;
        try {
            // GoogleIdTokenVerifier verifies signature, aud, iss and exp.
            token = verifier.verify(idToken);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new UnauthorizedException("Invalid Google ID token");
        } catch (IOException e) {
            // Google's rotating public keys could not be fetched.
            throw new ServiceUnavailableException("Google sign-in temporarily unavailable");
        }
        if (token == null) {
            throw new UnauthorizedException("Invalid Google ID token");
        }
        GoogleIdToken.Payload payload = token.getPayload();
        String subject = payload.getSubject();
        String email = payload.getEmail();
        if (subject == null || subject.isBlank() || subject.length() > 255
                || email == null || email.isBlank() || email.length() > 255
                || !Boolean.TRUE.equals(payload.getEmailVerified())) {
            throw new UnauthorizedException("Invalid Google ID token");
        }
        email = email.trim().toLowerCase(Locale.ROOT);
        if (!email.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
            throw new UnauthorizedException("Invalid Google ID token");
        }
        String name = payload.get("name") instanceof String n && !n.isBlank()
                ? n.trim() : "Google User";
        if (name.length() > 100) {
            name = name.substring(0, 100);
        }
        String picture = payload.get("picture") instanceof String p && !p.isBlank()
                ? p.trim() : null;
        if (picture != null && picture.length() > 255) {
            picture = null;
        }
        return new GoogleIdentity(subject, email, name, picture);
    }
}

