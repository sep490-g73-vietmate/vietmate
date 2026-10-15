package com.vietmate.account.service;

import com.vietmate.account.dto.RegisterRequest;
import com.vietmate.account.entity.User;

public interface AuthService {

    User register(RegisterRequest request);

    boolean verifyEmail(String email, String rawCode);

    void resendVerificationCode(String email);
}
