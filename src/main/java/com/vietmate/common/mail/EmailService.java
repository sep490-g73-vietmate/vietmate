package com.vietmate.common.mail;

public interface EmailService {
    void sendVerificationEmail(String toEmail, String code);

    /** A plain text email, e.g. the result of an ID verification (UC124, UC125). */
    void sendSimpleEmail(String toEmail, String subject, String body);
}
