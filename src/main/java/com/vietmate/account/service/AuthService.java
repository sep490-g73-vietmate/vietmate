package com.vietmate.account.service;

import com.vietmate.account.dto.ChangePasswordForm;
import com.vietmate.account.dto.RegisterRequest;
import com.vietmate.account.entity.User;

public interface AuthService {

    User register(RegisterRequest request);

    boolean verifyEmail(String email, String rawCode);

    void resendVerificationCode(String email);

    void processForgotPassword(String email, String baseUrl);

    boolean isPasswordResetTokenValid(String rawToken);

    void resetPassword(String rawToken, String newPassword, String confirmPassword);

    void changePassword(String email, ChangePasswordForm form);
}
