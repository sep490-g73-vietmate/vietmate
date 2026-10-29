package com.vietmate.common.mail;

public interface EmailService {
    void sendVerificationEmail(String toEmail, String code);
    void sendPasswordResetEmail(String toEmail, String resetLink);
}
