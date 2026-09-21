package com.company.project.service.impl;

import com.company.project.config.JwtTokenProvider;
import com.company.project.dto.request.ChangePasswordRequest;
import com.company.project.dto.request.CreateUserRequest;
import com.company.project.dto.request.LoginRequest;
import com.company.project.dto.request.RefreshRequest;
import com.company.project.dto.response.LoginResponse;
import com.company.project.dto.response.RefreshResponse;
import com.company.project.dto.response.UserResponse;
import com.company.project.entity.RefreshToken;
import com.company.project.entity.User;
import com.company.project.entity.enums.UserStatus;
import com.company.project.exception.BadRequestException;
import com.company.project.exception.DuplicateResourceException;
import com.company.project.exception.UnauthorizedException;
import com.company.project.mapper.UserMapper;
import com.company.project.repository.RefreshTokenRepository;
import com.company.project.repository.UserRepository;
import com.company.project.service.AuthService;
import com.company.project.service.UserService;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
class AuthServiceImpl implements AuthService {

    private final UserService userService;
    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;

    @Override
    @Transactional
    public UserResponse register(CreateUserRequest request) {
        if (request.getEmail() != null) {
            request.setEmail(request.getEmail().trim().toLowerCase(Locale.ROOT));
        }
        log.info("Registering new account");
        try {
            return userService.createUser(request);
        } catch (DuplicateResourceException ex) {
            // ponytail: generic message so responses don't confirm which emails exist
            throw new DuplicateResourceException("Email already registered");
        }
    }

    @Override
    @Transactional
    public LoginResponse login(LoginRequest request) {
        String email = request.getEmail() == null ? null : request.getEmail().trim().toLowerCase(Locale.ROOT);
        if (!userRepository.existsByEmail(email)) {
            throw new UnauthorizedException("Invalid email or password");
        }
        // Locked FIRST touch of the user entity (see UserRepository): the
        // password check below and the refresh-token insert run inside one
        // transaction holding the user-row write lock — the same lock order
        // (user first) as refresh/change-password — so a concurrent
        // change-password serializes here and a login that passed the old
        // password cannot land its session after the revoke.
        User user = userRepository.findByEmailAndStatus(email, UserStatus.ACTIVE)
                .orElseThrow(() -> new UnauthorizedException("Account is not active"));
        if (!passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            throw new UnauthorizedException("Invalid email or password");
        }
        log.info("User logged in");
        return LoginResponse.builder()
                .accessToken(jwtTokenProvider.generateAccessToken(user.getId()))
                .refreshToken(storeRefreshToken(user))
                .tokenType("Bearer")
                .expiresIn(jwtTokenProvider.getExpiresInSeconds())
                .user(userMapper.toResponse(user))
                .build();
    }

    @Override
    @Transactional
    public RefreshResponse refresh(RefreshRequest request) {
        Claims claims = parseRefreshClaims(request.getRefreshToken());
        if (!"REFRESH".equals(claims.get("type", String.class))) {
            throw new UnauthorizedException("Invalid refresh token");
        }
        // Lock the user row FIRST (same order as changePassword: user, then
        // token) so a concurrent change-password serializes here. Locking only
        // token rows would not suffice: a concurrent refresh could insert a
        // successor row invisible to an already-started SELECT under
        // READ_COMMITTED. Logout takes only the token lock, so no lock cycle.
        User user = findActiveUserForUpdate(subjectAsLong(claims));
        // Row-level write lock: concurrent uses of the same token serialize,
        // the loser observes the revoked row.
        RefreshToken stored = refreshTokenRepository.findByTokenHash(sha256Hex(request.getRefreshToken()))
                .orElseThrow(() -> new UnauthorizedException("Invalid refresh token"));
        if (!stored.getUser().getId().equals(user.getId())) {
            throw new UnauthorizedException("Invalid refresh token");
        }
        if (stored.isRevoked() || stored.isExpired()) {
            throw new UnauthorizedException("Invalid refresh token");
        }
        stored.setRevokedAt(Instant.now());
        refreshTokenRepository.save(stored);
        log.info("Token refreshed");
        return RefreshResponse.builder()
                .accessToken(jwtTokenProvider.generateAccessToken(user.getId()))
                .refreshToken(storeRefreshToken(user))
                .tokenType("Bearer")
                .expiresIn(jwtTokenProvider.getExpiresInSeconds())
                .build();
    }

    @Override
    @Transactional
    public void logout(RefreshRequest request) {
        Claims claims = parseRefreshClaims(request.getRefreshToken());
        if (!"REFRESH".equals(claims.get("type", String.class))) {
            throw new UnauthorizedException("Invalid refresh token");
        }
        // Same row-level lock as refresh: a concurrent refresh serializes here,
        // exactly one of logout/refresh wins and the loser sees a revoked row.
        RefreshToken stored = refreshTokenRepository.findByTokenHash(sha256Hex(request.getRefreshToken()))
                .orElseThrow(() -> new UnauthorizedException("Invalid refresh token"));
        if (stored.isRevoked() || stored.isExpired()) {
            throw new UnauthorizedException("Invalid refresh token");
        }
        stored.setRevokedAt(Instant.now());
        refreshTokenRepository.save(stored);
        log.info("User logged out");
    }

    @Override
    @Transactional
    public void changePassword(Long userId, ChangePasswordRequest request) {
        // Same user-row write lock as refresh (user first, then tokens):
        // a concurrent refresh serializes here and afterwards observes the
        // revoked rows, so no successor token escapes revocation.
        User user = findActiveUserForUpdate(userId);
        if (!passwordEncoder.matches(request.getCurrentPassword(), user.getPasswordHash())) {
            throw new UnauthorizedException("Invalid current password");
        }
        if (request.getCurrentPassword().equals(request.getNewPassword())) {
            throw new BadRequestException("New password must be different from current password");
        }
        user.setPasswordHash(passwordEncoder.encode(request.getNewPassword()));
        userRepository.save(user);
        List<RefreshToken> activeTokens = refreshTokenRepository.findByUserId(user.getId()).stream()
                .filter(token -> !token.isRevoked())
                .toList();
        Instant now = Instant.now();
        activeTokens.forEach(token -> token.setRevokedAt(now));
        refreshTokenRepository.saveAll(activeTokens);
        log.info("Password changed");
    }

    private User findActiveUserForUpdate(Long userId) {
        return userRepository.findByIdAndStatus(userId, UserStatus.ACTIVE)
                .orElseThrow(() -> new UnauthorizedException("Account is not active"));
    }

    private static Long subjectAsLong(Claims claims) {
        try {
            return Long.valueOf(claims.getSubject());
        } catch (NumberFormatException | NullPointerException e) {
            throw new UnauthorizedException("Invalid refresh token");
        }
    }

    private String storeRefreshToken(User user) {
        String token = jwtTokenProvider.generateRefreshToken(user.getId());
        Claims claims = jwtTokenProvider.parseToken(token);
        refreshTokenRepository.save(RefreshToken.builder()
                .user(user)
                .tokenHash(sha256Hex(token))
                .jti(claims.getId())
                .expiresAt(claims.getExpiration().toInstant())
                .build());
        return token;
    }

    private Claims parseRefreshClaims(String token) {
        if (token == null || token.isBlank()) {
            throw new UnauthorizedException("Invalid refresh token");
        }
        try {
            return jwtTokenProvider.parseToken(token);
        } catch (JwtException | IllegalArgumentException e) {
            throw new UnauthorizedException("Invalid refresh token");
        }
    }

    private static String sha256Hex(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
