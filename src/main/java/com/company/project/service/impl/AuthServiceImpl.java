package com.company.project.service.impl;

import com.company.project.config.JwtTokenProvider;
import com.company.project.dto.request.CreateUserRequest;
import com.company.project.dto.request.LoginRequest;
import com.company.project.dto.response.LoginResponse;
import com.company.project.dto.response.UserResponse;
import com.company.project.entity.User;
import com.company.project.entity.enums.UserStatus;
import com.company.project.exception.DuplicateResourceException;
import com.company.project.exception.UnauthorizedException;
import com.company.project.mapper.UserMapper;
import com.company.project.repository.UserRepository;
import com.company.project.service.AuthService;
import com.company.project.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
class AuthServiceImpl implements AuthService {

    private final UserService userService;
    private final UserRepository userRepository;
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
    public LoginResponse login(LoginRequest request) {
        String email = request.getEmail() == null ? null : request.getEmail().trim().toLowerCase(Locale.ROOT);
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new UnauthorizedException("Invalid email or password"));
        if (!passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            throw new UnauthorizedException("Invalid email or password");
        }
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new UnauthorizedException("Account is not active");
        }
        log.info("User logged in");
        return LoginResponse.builder()
                .accessToken(jwtTokenProvider.generateAccessToken(user.getId()))
                .tokenType("Bearer")
                .expiresIn(jwtTokenProvider.getExpiresInSeconds())
                .user(userMapper.toResponse(user))
                .build();
    }
}
