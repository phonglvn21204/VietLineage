package com.company.project.module.auth.service;

import com.company.project.module.auth.dto.request.ChangePasswordRequest;
import com.company.project.module.auth.dto.request.ForgotPasswordRequest;
import com.company.project.module.auth.dto.request.GoogleLoginRequest;
import com.company.project.module.auth.dto.request.LoginRequest;
import com.company.project.module.auth.dto.request.RefreshRequest;
import com.company.project.module.auth.dto.request.ResendVerificationOtpRequest;
import com.company.project.module.auth.dto.request.ResetPasswordRequest;
import com.company.project.module.auth.dto.request.VerifyEmailRequest;
import com.company.project.module.auth.dto.request.VerifyResetOtpRequest;
import com.company.project.module.auth.dto.response.LoginResponse;
import com.company.project.module.auth.dto.response.RefreshResponse;
import com.company.project.module.auth.dto.response.VerifyResetOtpResponse;
import com.company.project.module.user.dto.request.CreateUserRequest;
import com.company.project.module.user.dto.response.UserResponse;

public interface AuthService {
    UserResponse register(CreateUserRequest request);
    LoginResponse login(LoginRequest request);
    LoginResponse googleLogin(GoogleLoginRequest request);
    RefreshResponse refresh(RefreshRequest request);
    void logout(RefreshRequest request);
    void changePassword(Long userId, ChangePasswordRequest request);
    void forgotPassword(ForgotPasswordRequest request);
    VerifyResetOtpResponse verifyResetOtp(VerifyResetOtpRequest request);
    void resetPassword(ResetPasswordRequest request);
    void verifyEmail(VerifyEmailRequest request);
    void resendVerificationOtp(ResendVerificationOtpRequest request);
}

