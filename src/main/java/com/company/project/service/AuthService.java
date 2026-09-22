package com.company.project.service;

import com.company.project.dto.request.ChangePasswordRequest;
import com.company.project.dto.request.CreateUserRequest;
import com.company.project.dto.request.ForgotPasswordRequest;
import com.company.project.dto.request.GoogleLoginRequest;
import com.company.project.dto.request.LoginRequest;
import com.company.project.dto.request.RefreshRequest;
import com.company.project.dto.request.ResetPasswordRequest;
import com.company.project.dto.request.ResendVerificationOtpRequest;
import com.company.project.dto.request.VerifyEmailRequest;
import com.company.project.dto.request.VerifyResetOtpRequest;
import com.company.project.dto.response.LoginResponse;
import com.company.project.dto.response.RefreshResponse;
import com.company.project.dto.response.UserResponse;
import com.company.project.dto.response.VerifyResetOtpResponse;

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
