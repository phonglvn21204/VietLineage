package com.company.project.service.impl;

import com.company.project.entity.User;
import com.company.project.entity.enums.UserStatus;
import com.company.project.exception.DuplicateResourceException;
import com.company.project.repository.UserRepository;
import com.company.project.service.GoogleIdentity;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.Base64;

@Service
@RequiredArgsConstructor
public class GoogleAccountProvisioningService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private static final SecureRandom RANDOM = new SecureRandom();

    /**
     * Separate transaction: a DB unique collision rolls back ONLY this insert.
     * AuthServiceImpl can then retry by Google subject without a poisoned JPA
     * transaction. Never auto-link an existing password account by email.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Long findOrCreateId(GoogleIdentity identity) {
        var existing = userRepository.findIdByGoogleSubject(identity.subject());
        if (existing.isPresent()) {
            return existing.get();
        }
        if (userRepository.existsByEmail(identity.email())) {
            throw new DuplicateResourceException(
                    "Account already exists. Sign in with your existing method");
        }
        byte[] randomPassword = new byte[32];
        RANDOM.nextBytes(randomPassword);
        String unknownPassword = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(randomPassword);
        // Existing users.password_hash is NOT NULL. Store an unguessable BCrypt
        // hash, NOT the Google token or a shared dummy password. The user can
        // choose a password later using the verified email reset flow.
        User newUser = User.builder()
                .googleSubject(identity.subject())
                .email(identity.email())
                .passwordHash(passwordEncoder.encode(unknownPassword))
                .fullName(identity.fullName())
                .avatarUrl(identity.avatarUrl())
                .emailVerified(true)
                .phoneVerified(false)
                .status(UserStatus.ACTIVE)
                .build();
        return userRepository.saveAndFlush(newUser).getId();
    }
}
