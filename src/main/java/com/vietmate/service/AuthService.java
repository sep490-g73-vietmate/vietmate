package com.vietmate.service;

import com.vietmate.dto.RegisterRequest;
import com.vietmate.entity.User;

public interface AuthService {

    User register(RegisterRequest request);

    boolean verifyEmail(String email, String rawCode);

    void resendVerificationCode(String email);
}
