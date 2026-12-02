package com.company.project.module.auth.controller;

import com.company.project.common.exception.BadRequestException;
import com.company.project.common.response.ApiResponse;
import com.company.project.module.auth.dto.request.*;
import com.company.project.module.auth.dto.request.GoogleLinkRequest;
import com.company.project.module.auth.dto.response.LoginResponse;
import com.company.project.module.auth.dto.response.RefreshResponse;
import com.company.project.module.auth.dto.response.VerifyResetOtpResponse;
import com.company.project.module.auth.service.AuthService;
import com.company.project.module.auth.support.RefreshCookieSupport;
import com.company.project.module.user.dto.request.CreateUserRequest;
import com.company.project.module.user.dto.response.UserResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final RefreshCookieSupport refreshCookieSupport;

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<UserResponse> register(@Valid @RequestBody CreateUserRequest request) {
        return ApiResponse.created(authService.register(request));
    }

    @PostMapping("/login")
    public ApiResponse<LoginResponse> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletResponse response) {
        LoginResponse loginResponse = authService.login(request);
        refreshCookieSupport.addRefreshCookie(response, loginResponse.getRefreshToken());
        return ApiResponse.success(loginResponse);
    }

    @PostMapping("/google")
    public ApiResponse<LoginResponse> googleLogin(
            @Valid @RequestBody GoogleLoginRequest request,
            HttpServletResponse response) {
        LoginResponse loginResponse = authService.googleLogin(request);
        refreshCookieSupport.addRefreshCookie(response, loginResponse.getRefreshToken());
        return ApiResponse.success(loginResponse);
    }

    @PostMapping("/google/link")
    public ApiResponse<LoginResponse> linkGoogleAccount(
            @Valid @RequestBody GoogleLinkRequest request,
            HttpServletResponse response) {
        LoginResponse loginResponse = authService.linkGoogleAccount(request);
        refreshCookieSupport.addRefreshCookie(response, loginResponse.getRefreshToken());
        return ApiResponse.success(loginResponse);
    }

    @PostMapping("/refresh")
    public ApiResponse<RefreshResponse> refresh(
            @RequestBody(required = false) RefreshRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse response) {
        RefreshRequest resolved = resolveRefreshRequest(
                request, refreshCookieSupport.extractRefreshCookie(httpRequest));
        RefreshResponse refreshResponse = authService.refresh(resolved);
        refreshCookieSupport.addRefreshCookie(response, refreshResponse.getRefreshToken());
        return ApiResponse.success(refreshResponse);
    }

    @PostMapping("/logout")
    public ApiResponse<Void> logout(
            @RequestBody(required = false) RefreshRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse response) {
        RefreshRequest resolved = resolveRefreshRequest(
                request, refreshCookieSupport.extractRefreshCookie(httpRequest));
        authService.logout(resolved);
        refreshCookieSupport.clearRefreshCookie(response);
        return ApiResponse.success("Logged out", null);
    }

    private RefreshRequest resolveRefreshRequest(RefreshRequest request, String cookieRefreshToken) {
        String token = request != null && StringUtils.hasText(request.getRefreshToken())
                ? request.getRefreshToken()
                : cookieRefreshToken;
        if (!StringUtils.hasText(token)) {
            throw new BadRequestException("Refresh token is required");
        }
        RefreshRequest resolved = new RefreshRequest();
        resolved.setRefreshToken(token);
        return resolved;
    }

    @PostMapping("/forgot-password")
    public ApiResponse<Void> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        authService.forgotPassword(request);
        return ApiResponse.success(
                "If the email is registered, a reset code will be sent", null);
    }

    @PostMapping("/verify-reset-otp")
    public ApiResponse<VerifyResetOtpResponse> verifyResetOtp(
            @Valid @RequestBody VerifyResetOtpRequest request) {
        return ApiResponse.success("OTP verified", authService.verifyResetOtp(request));
    }

    @PostMapping("/reset-password")
    public ApiResponse<Void> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        authService.resetPassword(request);
        return ApiResponse.success("Password reset successfully", null);
    }

    @PostMapping("/verify-email")
    public ApiResponse<Void> verifyEmail(@Valid @RequestBody VerifyEmailRequest request) {
        authService.verifyEmail(request);
        return ApiResponse.success("Email verified", null);
    }

    @PostMapping("/resend-verification-otp")
    public ApiResponse<Void> resendVerificationOtp(
            @Valid @RequestBody ResendVerificationOtpRequest request) {
        authService.resendVerificationOtp(request);
        return ApiResponse.success(
                "If the email is registered and not yet verified, a verification code will be sent",
                null);
    }
}

