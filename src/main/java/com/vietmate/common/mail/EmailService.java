package com.vietmate.common.mail;

/** Gmail SMTP sender used by every module (API-06). Credentials come from MAIL_USERNAME / MAIL_PASSWORD in .env. */
public interface EmailService {

    boolean sendVerificationEmail(String toEmail, String code);
    void sendPasswordResetEmail(String toEmail, String resetLink);

    /**
     * Sends a plain-text email. Never throws: a failure is logged and reported by the return value,
     * so a broken mail server does not break the action that triggered the email.
     *
     * @return true when the SMTP server accepted the message
     */
    boolean send(String toEmail, String subject, String body);

    /** A plain text email, e.g. the result of an ID verification (UC124, UC125). Same as {@link #send}, without the result. */
    void sendSimpleEmail(String toEmail, String subject, String body);

    /** True when MAIL_USERNAME and MAIL_PASSWORD are set. */
    boolean isConfigured();
}
