package com.company.project.module.auth.service.impl;

import com.company.project.common.exception.*;
import com.company.project.common.security.JwtTokenProvider;
import com.company.project.common.service.mail.MailDeliveryException;
import com.company.project.common.service.mail.MailService;
import com.company.project.module.auth.dto.request.*;
import com.company.project.module.auth.dto.response.LoginResponse;
import com.company.project.module.auth.dto.response.RefreshResponse;
import com.company.project.module.auth.dto.response.VerifyResetOtpResponse;
import com.company.project.module.auth.entity.EmailVerificationOtp;
import com.company.project.module.auth.entity.PasswordResetOtp;
import com.company.project.module.auth.entity.PasswordResetToken;
import com.company.project.module.auth.entity.RefreshToken;
import com.company.project.module.auth.exception.GoogleAccountLinkException;
import com.company.project.module.auth.repository.EmailVerificationOtpRepository;
import com.company.project.module.auth.repository.PasswordResetOtpRepository;
import com.company.project.module.auth.repository.PasswordResetTokenRepository;
import com.company.project.module.auth.repository.RefreshTokenRepository;
import com.company.project.module.auth.service.*;
import com.company.project.module.user.dto.request.CreateUserRequest;
import com.company.project.module.user.dto.response.UserResponse;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.user.mapper.UserMapper;
import com.company.project.module.user.repository.UserRepository;
import com.company.project.module.user.service.UserService;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.*;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
class AuthServiceImpl implements AuthService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Pattern GOOGLE_SUBJECT_UNIQUE = Pattern.compile(
            "(?:public\\.)?uk_users_google_subject(?:_index_[a-z0-9]+)?");
    private final UserService userService;
    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordResetOtpRepository otpRepository;
    private final PasswordResetTokenRepository resetTokenRepository;
    private final EmailVerificationOtpRepository verificationOtpRepository;
    private final ForgotPasswordRateLimiter forgotPasswordRateLimiter;
    private final EmailVerificationRateLimiter verificationRateLimiter;
    private final MailQueueOutageGuard mailQueueOutageGuard;
    private final OtpHashService otpHashService;
    private final MailService mailService;
    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;
    private final GoogleIdTokenVerifierPort googleVerifier;
    private final GoogleAccountProvisioningService googleAccountProvisioningService;

    private static Long subjectAsLong(Claims claims) {
        try {
            return Long.valueOf(claims.getSubject());
        } catch (NumberFormatException | NullPointerException e) {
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

    @Override
    @Transactional
    public UserResponse register(CreateUserRequest request) {
        if (request.getEmail() != null) {
            request.setEmail(request.getEmail().trim().toLowerCase(Locale.ROOT));
        }
        log.info("Registering new account");
        final UserResponse created;
        try {
            created = userService.createUser(request);
        } catch (DuplicateResourceException ex) {
            // ponytail: generic message so responses don't confirm which emails exist
            throw new DuplicateResourceException("Email already registered");
        }
        // Queue admission happens inside the transaction; Resend delivery waits for commit.
        // A full queue rolls back registration, but a later provider failure does not.
        String otp = issueVerificationOtp(created.getId());
        try {
            mailService.sendEmailVerificationOtp(created.getEmail(), otp);
        } catch (MailDeliveryException e) {
            mailQueueOutageGuard.markDown();
            throw e;
        }
        mailQueueOutageGuard.markUp();
        return created;
    }

    /**
     * Mints a fresh activation code, superseding any older unused ones, and
     * returns the plaintext code so the caller can deliver it. The stored
     * row only ever carries the hash.
     */
    private String issueVerificationOtp(Long userId) {
        Instant moment = Instant.now();
        List<EmailVerificationOtp> stale =
                verificationOtpRepository.findByUserIdAndUsedAtIsNull(userId);
        stale.forEach(row -> row.setUsedAt(moment));
        verificationOtpRepository.saveAll(stale);

        String otp = String.format(Locale.ROOT, "%06d", SECURE_RANDOM.nextInt(1_000_000));
        verificationOtpRepository.save(EmailVerificationOtp.builder()
                .user(userRepository.getReferenceById(userId))
                .otpHash(otpHashService.hash("EMAIL_VERIFY", otp))
                .expiresAt(moment.plusSeconds(
                        PasswordResetPolicy.OTP_EXPIRY_MINUTES * 60L))
                .build());
        return otp;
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
        // Gate LAST among the credential checks, FIRST before any token is
        // minted: wrong passwords still get the generic 401 above (no oracle
        // on verification state), while a correct password on an unverified
        // account gets 403 — and no JWT, no refresh row, no family is created.
        if (!user.isEmailVerified()) {
            throw new AccessDeniedException("Email verification required");
        }
        log.info("User logged in");
        return issueLoginResponse(user);
    }

    /**
     * Google ID Token is never a VietLineage access/refresh token.
     */
    @Override
    @Transactional
    public LoginResponse googleLogin(GoogleLoginRequest request) {
        GoogleIdentity identity = googleVerifier.verify(request.getIdToken());
        Long userId = userRepository.findIdByGoogleSubject(identity.subject()).orElse(null);
        if (userId == null) {
            try {
                userId = googleAccountProvisioningService.findOrCreateId(identity);
            } catch (DataIntegrityViolationException conflict) {
                // REQUIRES_NEW rolled the failed insert back, so the outer TX
                // remains usable. This may be a concurrent first login by
                // the SAME Google subject or an email collision by another.
                userId = userRepository.findIdByGoogleSubject(identity.subject())
                        .orElseThrow(() -> userRepository.existsByEmail(identity.email())
                                ? GoogleAccountLinkException.required() : conflict);
            }
        }
        // Scalar subject lookup first, then FIRST entity touch is the user-row
        // write lock. This serializes with change-password/refresh/login.
        User user = findActiveUserForUpdate(userId);
        if (!identity.subject().equals(user.getGoogleSubject())) {
            throw new UnauthorizedException("Invalid Google account");
        }
        if (!user.isEmailVerified()) {
            throw new AccessDeniedException("Email verification required");
        }
        log.info("User logged in with Google");
        return issueLoginResponse(user);
    }

    @Override
    @Transactional
    public LoginResponse linkGoogleAccount(GoogleLinkRequest request) {
        GoogleIdentity identity = googleVerifier.verify(request.getIdToken());
        // The email comes from the verified Google token. The active user row is
        // locked before password checks and held through binding and token issuance.
        User user = userRepository.findByEmailAndStatus(identity.email(), UserStatus.ACTIVE)
                .orElseThrow(GoogleAccountLinkException::invalidPassword);
        if (!passwordEncoder.matches(request.getCurrentPassword(), user.getPasswordHash())) {
            throw GoogleAccountLinkException.invalidPassword();
        }
        if (!user.isEmailVerified()) {
            throw new AccessDeniedException("Email verification required");
        }
        String linkedSubject = user.getGoogleSubject();
        if (linkedSubject != null && !linkedSubject.equals(identity.subject())) {
            throw GoogleAccountLinkException.alreadyLinked();
        }
        if (linkedSubject == null) {
            if (userRepository.findIdByGoogleSubject(identity.subject()).isPresent()) {
                throw GoogleAccountLinkException.alreadyLinked();
            }
            user.setGoogleSubject(identity.subject());
            try {
                userRepository.saveAndFlush(user);
            } catch (DataIntegrityViolationException conflict) {
                if (isGoogleSubjectUniqueViolation(conflict)) {
                    throw GoogleAccountLinkException.alreadyLinked();
                }
                throw conflict;
            }
        }
        log.info("User confirmed Google account link");
        return issueLoginResponse(user);
    }

    private boolean isGoogleSubjectUniqueViolation(DataIntegrityViolationException conflict) {
        for (Throwable cause = conflict; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation
                    && "23505".equals(violation.getSQLState()) && violation.getConstraintName() != null) {
                String name = violation.getConstraintName().replace("\"", "")
                        .toLowerCase(Locale.ROOT).split("\\s+", 2)[0];
                return GOOGLE_SUBJECT_UNIQUE.matcher(name).matches();
            }
        }
        return false;
    }

    /**
     * Same refresh-family issuance for password and Google login.
     */
    private LoginResponse issueLoginResponse(User user) {
        user.setLastInteractiveAt(Instant.now());
        return LoginResponse.builder()
                .accessToken(jwtTokenProvider.generateAccessToken(user.getId()))
                .refreshToken(storeRefreshToken(user, UUID.randomUUID().toString()))
                .tokenType("Bearer")
                .expiresIn(jwtTokenProvider.getExpiresInSeconds())
                .user(userMapper.toResponse(user))
                .build();
    }

    /**
     * Commits the family revocation even though the reuse path answers 401:
     * without {@code noRollbackFor} the kill would roll back with the very
     * exception it reports, leaving the stolen family alive. Safe to scope
     * this way because every other {@code UnauthorizedException} in this
     * method is thrown before any write happens — only the reuse branch
     * mutates and then throws.
     */
    @Override
    @Transactional(noRollbackFor = UnauthorizedException.class)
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
        if (stored.isExpired()) {
            throw new UnauthorizedException("Invalid refresh token");
        }
        if (stored.isRotated()) {
            // Reuse of a consumed token: assume theft, kill the whole family.
            // A merely logged-out/changed/reset token has no successor linked
            // and stays a plain 401 below — never a family kill.
            revokeFamily(stored.getFamilyId());
            throw new UnauthorizedException("Invalid refresh token");
        }
        if (stored.isRevoked()) {
            throw new UnauthorizedException("Invalid refresh token");
        }
        String newToken = jwtTokenProvider.generateRefreshToken(user.getId());
        stored.setRevokedAt(Instant.now());
        stored.setReplacedByTokenHash(sha256Hex(newToken));
        refreshTokenRepository.save(stored);
        log.info("Token refreshed");
        return RefreshResponse.builder()
                .accessToken(jwtTokenProvider.generateAccessToken(user.getId()))
                .refreshToken(persistRefreshToken(user, stored.getFamilyId(), newToken))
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
        user.setPasswordChangedAt(Instant.now());
        userRepository.save(user);
        List<RefreshToken> activeTokens = refreshTokenRepository.findByUserId(user.getId()).stream()
                .filter(token -> !token.isRevoked())
                .toList();
        Instant now = Instant.now();
        activeTokens.forEach(token -> token.setRevokedAt(now));
        refreshTokenRepository.saveAll(activeTokens);
        log.info("Password changed");
    }

    @Override
    @Transactional
    public void forgotPassword(ForgotPasswordRequest request) {
        // Email-independent first: a tripped global limiter or a known queue
        // outage answers identically for every address, so neither can leak
        // registration state.
        forgotPasswordRateLimiter.check();
        if (mailQueueOutageGuard.isDown()) {
            throw new ServiceUnavailableException("Email service temporarily unavailable");
        }
        String email = request.getEmail() == null ? null
                : request.getEmail().trim().toLowerCase(Locale.ROOT);
        if (email == null) {
            return;
        }
        // Scalar id first: loads NO User entity, so both locked reads below
        // stay this transaction's FIRST touch of those rows (same stale-
        // instance pitfall as verifyResetOtp — see UserRepository).
        Long userId = userRepository.findIdByEmail(email).orElse(null);
        // Locked OTP rows BEFORE the user row: the same OTP -> user order
        // verifyResetOtp uses, so a verify holding a code row and this forgot
        // superseding it serialize instead of deadlocking (neither can hold
        // one and wait on the other out of order).
        //
        // ID-only lock acquisition: SELECT id ... FOR UPDATE locks the same
        // rows without loading entities, so the locked entity re-read AFTER
        // the user lock below stays the FIRST entity touch and cannot hand
        // back a stale copy that would overwrite a concurrent verify's
        // attempts increment (lost update). A lock on an empty set locks
        // nothing — the user-row lock below is the serialization point when
        // no OTP row exists yet.
        //
        // This first read is lock acquisition only: a concurrent forgot that
        // committed while this query waited is invisible to the snapshot it
        // started with, so deciding cooldown on it could mint a second live
        // OTP. The decision below always uses the re-read taken AFTER the
        // user lock, i.e. strictly after every serialized predecessor.
        if (userId != null) {
            otpRepository.lockUnusedIds(userId);
        }
        // THEN the shared user-row lock: the active gate below reads the
        // freshly locked row, never a snapshot taken before a concurrent
        // change. Unknown or inactive accounts answer with the same generic
        // 200 and no mail.
        Optional<User> lockedUser = userId == null ? Optional.empty()
                : userRepository.findByIdAndStatus(userId, UserStatus.ACTIVE);
        if (lockedUser.isEmpty()) {
            return;
        }
        User user = lockedUser.get();
        LocalDateTime now = LocalDateTime.now();
        // Per-address limits stay enforced server-side but silent, mirroring
        // resend-verification: a distinct 429 here would reintroduce
        // enumeration. Decided on fresh reads taken AFTER the user lock
        // (never the pre-lock snapshot): the loser of a double-forgot race
        // sees the winner's seconds-old code here and stays silent instead
        // of minting a second live OTP. Cooldown stays on the latest row
        // overall (used or not) so a code issued seconds ago — even one
        // already consumed by a concurrent verify — still gates a resend.
        boolean limited = otpRepository.findFirstByUserIdOrderByIdDesc(userId)
                .map(latest -> latest.getCreatedAt()
                        .plusSeconds(PasswordResetPolicy.RESEND_COOLDOWN_SECONDS)
                        .isAfter(now))
                .orElse(false)
                || otpRepository.countByUserIdAndCreatedAtAfter(
                userId, now.minusHours(1))
                >= PasswordResetPolicy.MAX_SENDS_PER_HOUR;
        if (limited) {
            return;
        }
        // Only the newest code stays valid: every still-unused row is
        // superseded, so the query in verifyResetOtp (latest unused) can
        // never resurrect an older code after a newer one was issued, and a
        // code consumed by a concurrent verify is already used and simply
        // untouched here.
        //
        // Bulk UPDATE, not read-modify-write: it touches only usedAt, so a
        // concurrent verify's attempts increment on the same row cannot be
        // overwritten (lost update). The OTP row locks from lockUnusedIds
        // above are still held, preserving OTP -> user order.
        Instant moment = Instant.now();
        otpRepository.supersedeUnused(userId, moment);

        String otp = String.format(Locale.ROOT, "%06d", SECURE_RANDOM.nextInt(1_000_000));
        otpRepository.save(PasswordResetOtp.builder()
                .user(user)
                .otpHash(otpHashService.hash(otp))
                .expiresAt(moment.plusSeconds(
                        PasswordResetPolicy.OTP_EXPIRY_MINUTES * 60L))
                .build());
        // Queue rejection rolls back the OTP; provider failure after commit does not.
        try {
            mailService.sendPasswordResetOtp(email, otp);
        } catch (MailDeliveryException e) {
            mailQueueOutageGuard.markDown();
            throw e;
        }
        mailQueueOutageGuard.markUp();
    }

    /**
     * Commits failure bookkeeping (wrong-attempt counter, expired cleanup)
     * even though rejection paths throw {@link BadRequestException}: without
     * {@code noRollbackFor} the counter would roll back with the very
     * exception it just recorded, and brute force could never lock a code.
     * Success-path mutations commit normally either way.
     */
    @Override
    @Transactional(noRollbackFor = BadRequestException.class)
    public VerifyResetOtpResponse verifyResetOtp(VerifyResetOtpRequest request) {
        String email = request.getEmail() == null ? null
                : request.getEmail().trim().toLowerCase(Locale.ROOT);
        if (email == null) {
            throw new BadRequestException("Invalid verification code");
        }
        // Scalar id lookup: loads NO User entity, so both locked reads below
        // stay this transaction's FIRST touch of those rows. A finder that
        // loads the entity would leave a possibly-stale copy in the
        // persistence context and the locked read would hand that copy back
        // instead of the freshly locked row (Task 7 lesson, pitfall documented
        // on UserRepository#findByEmailAndStatus).
        Long userId = userRepository.findIdByEmail(email)
                .orElseThrow(() -> new BadRequestException("Invalid verification code"));
        // Locked FIRST entity touch of the OTP row: concurrent guesses
        // serialize on the attempts counter and exactly one verification can
        // consume it.
        PasswordResetOtp otpRow = otpRepository
                .findFirstByUserIdAndUsedAtIsNullOrderByIdDesc(userId)
                .orElseThrow(() -> new BadRequestException("Invalid verification code"));
        // Every rejection below answers with the same generic message: distinct
        // expired/locked texts would tell a prober whether a code was issued
        // for this address. The attempts counter and expiry cleanup still run
        // (see noRollbackFor) — only the outward wording is unified.
        if (otpRow.isExpired()) {
            otpRow.setUsedAt(Instant.now());
            otpRepository.save(otpRow);
            throw new BadRequestException("Invalid verification code");
        }
        if (otpRow.getAttempts() >= PasswordResetPolicy.MAX_WRONG_ATTEMPTS) {
            throw new BadRequestException("Invalid verification code");
        }
        if (!otpHashService.matches(request.getOtp(), otpRow.getOtpHash())) {
            otpRow.setAttempts(otpRow.getAttempts() + 1);
            otpRepository.save(otpRow);
            throw new BadRequestException("Invalid verification code");
        }
        // Correct code: NOW take the shared user-row lock — own table first,
        // then the user row, the same order every other flow uses, so there is
        // no cycle with reset-password/login/refresh/change-password — and
        // check ACTIVE on that locked, freshly loaded row. Deliberately after
        // the code check: the 401 branch keeps requiring a real code, so it
        // cannot serve as an account-state oracle to a caller without one.
        User user = findActiveUserForUpdate(userId);
        otpRow.setUsedAt(Instant.now());
        otpRepository.save(otpRow);

        byte[] raw = new byte[PasswordResetPolicy.RESET_TOKEN_BYTES];
        SECURE_RANDOM.nextBytes(raw);
        String resetToken = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        resetTokenRepository.save(PasswordResetToken.builder()
                .user(user)
                .tokenHash(sha256Hex(resetToken))
                .expiresAt(Instant.now().plusSeconds(
                        PasswordResetPolicy.RESET_TOKEN_EXPIRY_MINUTES * 60L))
                .build());
        return VerifyResetOtpResponse.builder()
                .resetToken(resetToken)
                .expiresIn(PasswordResetPolicy.RESET_TOKEN_EXPIRY_MINUTES * 60L)
                // Straight from the locked row: null stays null for rows that
                // predate the column, never fabricated from "now".
                .passwordChangedAt(user.getPasswordChangedAt())
                .build();
    }

    @Override
    @Transactional
    public void resetPassword(ResetPasswordRequest request) {
        if (request.getResetToken() == null || request.getResetToken().isBlank()) {
            throw new BadRequestException("Invalid or expired reset token");
        }
        // FIRST touch: the locked reset-token row (fresh by construction).
        // This table is exclusive to this flow, so locking it before the user
        // row cannot form a cycle: every other flow locks the user row first
        // and never touches this table.
        PasswordResetToken stored = resetTokenRepository
                .findByTokenHash(sha256Hex(request.getResetToken()))
                .orElseThrow(() -> new BadRequestException("Invalid or expired reset token"));
        // THEN the shared user-row lock, same as login/refresh/change-password.
        User user = userRepository.findByIdAndStatus(
                        stored.getUser().getId(), UserStatus.ACTIVE)
                .orElseThrow(() -> new UnauthorizedException("Account is not active"));
        if (!stored.getUser().getId().equals(user.getId())) {
            throw new BadRequestException("Invalid or expired reset token");
        }
        if (stored.isUsed()) {
            throw new BadRequestException("Reset token has already been used");
        }
        if (stored.isExpired()) {
            throw new BadRequestException("Invalid or expired reset token");
        }
        // Same-password guard BEFORE any mutation: the locked token row is
        // released untouched, so this resetToken can still set a DIFFERENT
        // password until it expires, and the refresh tokens stay valid.
        // passwordChangedAt is deliberately not touched on this path either.
        if (passwordEncoder.matches(request.getNewPassword(), user.getPasswordHash())) {
            throw new BadRequestException("New password must be different from current password");
        }
        user.setPasswordHash(passwordEncoder.encode(request.getNewPassword()));
        user.setPasswordChangedAt(Instant.now());
        userRepository.save(user);
        stored.setUsedAt(Instant.now());
        resetTokenRepository.save(stored);
        List<RefreshToken> activeTokens = refreshTokenRepository.findByUserId(user.getId()).stream()
                .filter(token -> !token.isRevoked())
                .toList();
        Instant now = Instant.now();
        activeTokens.forEach(token -> token.setRevokedAt(now));
        refreshTokenRepository.saveAll(activeTokens);
        log.info("Password reset completed");
    }

    /**
     * Same failure-bookkeeping contract as {@link #verifyResetOtp}: the
     * attempts counter must survive the rejecting exception.
     */
    @Override
    @Transactional(noRollbackFor = BadRequestException.class)
    public void verifyEmail(VerifyEmailRequest request) {
        String email = request.getEmail() == null ? null
                : request.getEmail().trim().toLowerCase(Locale.ROOT);
        if (email == null) {
            throw new BadRequestException("Invalid verification code");
        }
        // Scalar id lookup: loads NO User entity, so the locked OTP read
        // below stays this transaction's FIRST touch of that row.
        Long userId = userRepository.findIdByEmail(email)
                .orElseThrow(() -> new BadRequestException("Invalid verification code"));
        // Locked FIRST entity touch of the OTP row: concurrent guesses
        // serialize on the attempts counter and exactly one verification can
        // consume it.
        EmailVerificationOtp otpRow = verificationOtpRepository
                .findFirstByUserIdAndUsedAtIsNullOrderByIdDesc(userId)
                .orElseThrow(() -> new BadRequestException("Invalid verification code"));
        // Every rejection below answers with the same generic message.
        if (otpRow.isExpired()) {
            otpRow.setUsedAt(Instant.now());
            verificationOtpRepository.save(otpRow);
            throw new BadRequestException("Invalid verification code");
        }
        if (otpRow.getAttempts() >= PasswordResetPolicy.MAX_WRONG_ATTEMPTS) {
            throw new BadRequestException("Invalid verification code");
        }
        if (!otpHashService.matches("EMAIL_VERIFY", request.getOtp(), otpRow.getOtpHash())) {
            otpRow.setAttempts(otpRow.getAttempts() + 1);
            verificationOtpRepository.save(otpRow);
            throw new BadRequestException("Invalid verification code");
        }
        // Correct code: NOW take the shared user-row lock — own table first,
        // then the user row, an order no other flow can cycle with (nothing
        // else touches this table) — and flip the flag on that locked, fresh
        // row. Deliberately after the code check: the 401 branch keeps
        // requiring a real code, so it cannot serve as an account-state
        // oracle. Status is never touched: verifying must not reactivate a
        // locked account.
        User user = findActiveUserForUpdate(userId);
        user.setEmailVerified(true);
        userRepository.save(user);
        otpRow.setUsedAt(Instant.now());
        verificationOtpRepository.save(otpRow);
        log.info("Email verified");
    }

    @Override
    @Transactional
    public void resendVerificationOtp(ResendVerificationOtpRequest request) {
        // Email-independent first, same as forgot-password.
        verificationRateLimiter.check();
        if (mailQueueOutageGuard.isDown()) {
            throw new ServiceUnavailableException("Email service temporarily unavailable");
        }
        String email = request.getEmail() == null ? null
                : request.getEmail().trim().toLowerCase(Locale.ROOT);
        if (email == null) {
            return;
        }
        // Scalar id first: loads NO User entity, so both locked reads below
        // stay this transaction's FIRST touch of those rows (same stale-
        // instance pitfall as verifyEmail — see UserRepository).
        Long userId = userRepository.findIdByEmail(email).orElse(null);
        // Locked OTP rows BEFORE the user row: the same OTP -> user order
        // verifyEmail uses, so a verify holding a code row and this resend
        // superseding it serialize instead of deadlocking (neither can hold
        // one and wait on the other out of order).
        //
        // This first read is lock acquisition only: a concurrent resend that
        // committed while this query waited is invisible to the snapshot it
        // started with, so deciding cooldown on it could mint a second live
        // OTP. The decision below always uses the re-read taken AFTER the
        // user lock, i.e. strictly after every serialized predecessor.
        if (userId != null) {
            verificationOtpRepository.findByUserIdAndUsedAtIsNullOrderByIdDesc(userId);
        }
        // THEN the shared user-row lock: the verified/active gate below reads
        // the freshly locked row, never a snapshot taken before a concurrent
        // verify committed. Unknown, ineligible, or already-verified accounts
        // all answer with the same generic 200 and no mail.
        Optional<User> lockedUser = userId == null ? Optional.empty()
                : userRepository.findByIdAndStatus(userId, UserStatus.ACTIVE);
        if (lockedUser.isEmpty() || lockedUser.get().isEmailVerified()) {
            return;
        }
        User user = lockedUser.get();
        LocalDateTime now = LocalDateTime.now();
        // Per-address limits stay enforced server-side but silent, mirroring
        // forgot-password: a distinct 429 here would reintroduce enumeration.
        // Decided on a fresh locked read (never the pre-lock snapshot): the
        // loser of a double-resend race sees the winner's seconds-old code
        // here and stays silent instead of minting a second live OTP.
        List<EmailVerificationOtp> freshOtps =
                verificationOtpRepository.findByUserIdAndUsedAtIsNullOrderByIdDesc(userId);
        boolean limited = freshOtps.stream().findFirst()
                .map(latest -> latest.getCreatedAt()
                        .plusSeconds(PasswordResetPolicy.RESEND_COOLDOWN_SECONDS)
                        .isAfter(now))
                .orElse(false)
                || verificationOtpRepository.countByUserIdAndCreatedAtAfter(
                user.getId(), now.minusHours(1))
                >= PasswordResetPolicy.MAX_SENDS_PER_HOUR;
        if (limited) {
            return;
        }
        Instant moment = Instant.now();
        freshOtps.forEach(row -> row.setUsedAt(moment));
        verificationOtpRepository.saveAll(freshOtps);

        String otp = String.format(Locale.ROOT, "%06d", SECURE_RANDOM.nextInt(1_000_000));
        verificationOtpRepository.save(EmailVerificationOtp.builder()
                .user(user)
                .otpHash(otpHashService.hash("EMAIL_VERIFY", otp))
                .expiresAt(moment.plusSeconds(
                        PasswordResetPolicy.OTP_EXPIRY_MINUTES * 60L))
                .build());
        try {
            mailService.sendEmailVerificationOtp(email, otp);
        } catch (MailDeliveryException e) {
            mailQueueOutageGuard.markDown();
            throw e;
        }
        mailQueueOutageGuard.markUp();
    }

    private User findActiveUserForUpdate(Long userId) {
        return userRepository.findByIdAndStatus(userId, UserStatus.ACTIVE)
                .orElseThrow(() -> new UnauthorizedException("Account is not active"));
    }

    private String storeRefreshToken(User user, String familyId) {
        return persistRefreshToken(user, familyId,
                jwtTokenProvider.generateRefreshToken(user.getId()));
    }

    private String persistRefreshToken(User user, String familyId, String token) {
        Claims claims = jwtTokenProvider.parseToken(token);
        refreshTokenRepository.save(RefreshToken.builder()
                .user(user)
                .tokenHash(sha256Hex(token))
                .jti(claims.getId())
                .familyId(familyId)
                .expiresAt(claims.getExpiration().toInstant())
                .build());
        return token;
    }

    /**
     * Revokes every still-live row of one login session, keeping history.
     * Idempotent: concurrent reuse detections serialize on the user-row lock
     * and the second one simply finds nothing left to revoke.
     */
    private void revokeFamily(String familyId) {
        Instant now = Instant.now();
        List<RefreshToken> rows = refreshTokenRepository.findByFamilyId(familyId);
        List<RefreshToken> live = rows.stream()
                .filter(token -> !token.isRevoked())
                .toList();
        live.forEach(token -> token.setRevokedAt(now));
        refreshTokenRepository.saveAll(live);
        // No user id, no token material: a reuse signal, nothing attributable.
        log.warn("Refresh token reuse detected, family revoked");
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
}

