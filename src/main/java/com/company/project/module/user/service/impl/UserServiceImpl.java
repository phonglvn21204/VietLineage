package com.company.project.module.user.service.impl;

import com.company.project.common.exception.BadRequestException;
import com.company.project.common.exception.DuplicateResourceException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.common.exception.UnauthorizedException;
import com.company.project.common.response.PageResponse;
import com.company.project.module.user.dto.request.CreateUserRequest;
import com.company.project.module.user.dto.request.UpdateMyProfileRequest;
import com.company.project.module.user.dto.request.UpdateUserRequest;
import com.company.project.module.user.dto.response.UserResponse;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.user.mapper.UserMapper;
import com.company.project.module.user.repository.UserRepository;
import com.company.project.module.user.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.time.Instant;
import java.util.Locale;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
class UserServiceImpl implements UserService {

    private static final int MAX_NAME_LENGTH = 100;
    // User.avatarUrl has the existing default JPA VARCHAR(255).
    private static final int MAX_AVATAR_URL_LENGTH = 255;

    private final UserRepository userRepository;
    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;

    @Override
    @Transactional
    public UserResponse createUser(CreateUserRequest request) {
        log.info("Creating user with email={}", request.getEmail());
        if (userRepository.existsByEmail(request.getEmail())) {
            throw new DuplicateResourceException("Email already exists: " + request.getEmail());
        }
        User user = userMapper.toEntity(request);
        user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        user.setStatus(UserStatus.ACTIVE);
        user.setEmailVerified(false);
        user.setPasswordChangedAt(Instant.now());
        return userMapper.toResponse(userRepository.save(user));
    }

    @Override
    public UserResponse getUserById(Long id) {
        return userRepository.findById(id)
                .map(userMapper::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("User", id));
    }

    @Override
    public PageResponse<UserResponse> getAllUsers(Pageable pageable) {
        return PageResponse.from(userRepository.findAll(pageable).map(userMapper::toResponse));
    }

    @Override
    public PageResponse<UserResponse> getUsersByStatus(UserStatus status, Pageable pageable) {
        return PageResponse.from(userRepository.findByStatus(status, pageable).map(userMapper::toResponse));
    }

    /**
     * Dedicated self-profile API. JWT principal is the only source of userId.
     * Lock the active user row first, consistent with phone OTP and auth flows.
     * Changes to phone/email/credential/status/Google subject are not allowed.
     */
    @Override
    @Transactional
    public UserResponse updateMyProfile(Long id, UpdateMyProfileRequest request) {
        String normalizedName = request.fullNameProvided()
                ? normalizeFullName(request.fullName()) : null;
        String normalizedAvatar = request.avatarUrlProvided()
                ? normalizeAvatarUrl(request.avatarUrl()) : null;

        User user = userRepository.findByIdAndStatus(id, UserStatus.ACTIVE)
                .orElseThrow(() -> new UnauthorizedException("Account is not active"));
        if (request.fullNameProvided()) {
            user.setFullName(normalizedName);
        }
        if (request.avatarUrlProvided()) {
            user.setAvatarUrl(normalizedAvatar);
        }
        log.info("User {} updated own profile", id);
        return userMapper.toResponse(userRepository.save(user));
    }

    /**
     * Existing owner-only PUT /users/{id}; retain it for API compatibility.
     */
    @Override
    @Transactional
    public UserResponse updateUser(Long id, UpdateUserRequest request) {
        if (request.getPhone() != null) {
            throw new BadRequestException("Use the phone OTP workflow to change phone number");
        }
        String normalizedName = request.getFullName() != null
                ? normalizeFullName(request.getFullName()) : null;
        String normalizedAvatar = request.getAvatarUrl() != null
                ? normalizeAvatarUrl(request.getAvatarUrl()) : null;

        User user = userRepository.findByIdAndStatus(id, UserStatus.ACTIVE)
                .orElseThrow(() -> new UnauthorizedException("Account is not active"));
        if (request.getFullName() != null) {
            user.setFullName(normalizedName);
        }
        if (request.getAvatarUrl() != null) {
            user.setAvatarUrl(normalizedAvatar);
        }
        return userMapper.toResponse(userRepository.save(user));
    }

    private String normalizeFullName(String name) {
        if (name == null) {
            throw new BadRequestException("fullName cannot be null");
        }
        String normalized = name.strip();
        if (normalized.length() < 2 || normalized.length() > MAX_NAME_LENGTH) {
            throw new BadRequestException("fullName must contain 2 to 100 characters");
        }
        return normalized;
    }

    /**
     * Validates a URL syntactically only; never fetches user-supplied URLs.
     */
    private String normalizeAvatarUrl(String avatarUrl) {
        if (avatarUrl == null || avatarUrl.isBlank()) {
            return null;
        }
        String normalized = avatarUrl.strip();
        if (normalized.length() > MAX_AVATAR_URL_LENGTH) {
            throw new BadRequestException("avatarUrl must contain at most 255 characters");
        }
        try {
            URI uri = URI.create(normalized);
            String scheme = uri.getScheme();
            if (scheme == null
                    || !("https".equals(scheme.toLowerCase(Locale.ROOT))
                    || "http".equals(scheme.toLowerCase(Locale.ROOT)))
                    || uri.getHost() == null
                    || uri.getUserInfo() != null) {
                throw new BadRequestException("avatarUrl must be an absolute HTTP(S) URL");
            }
        } catch (IllegalArgumentException ex) {
            throw new BadRequestException("avatarUrl must be an absolute HTTP(S) URL");
        }
        return normalized;
    }

    @Override
    @Transactional
    public void deactivateUser(Long id) {
        log.info("Deactivating user id={}", id);
        User user = userRepository.findByIdAndStatus(id, UserStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("User", id));
        user.setStatus(UserStatus.INACTIVE);
        userRepository.save(user);
    }
}

