package com.vietmate.service;

public interface EmailService {
    void sendVerificationEmail(String toEmail, String code);
}
