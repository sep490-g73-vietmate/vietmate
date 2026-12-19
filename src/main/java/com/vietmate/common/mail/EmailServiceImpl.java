package com.vietmate.common.mail;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
public class EmailServiceImpl implements EmailService {

    private static final Logger log = LoggerFactory.getLogger(EmailServiceImpl.class);

    private final JavaMailSender mailSender;
    private final String mailFrom;
    private final String mailPassword;

    public EmailServiceImpl(@Autowired(required = false) JavaMailSender mailSender,
                            @Value("${spring.mail.username:}") String mailFrom,
                            @Value("${spring.mail.password:}") String mailPassword) {
        this.mailSender = mailSender;
        this.mailFrom = mailFrom;
        this.mailPassword = mailPassword;
    }

    @Override
    public boolean isConfigured() {
        return mailSender != null && mailFrom != null && !mailFrom.isBlank()
                && mailPassword != null && !mailPassword.isBlank();
    }

    @Override
    public boolean sendVerificationEmail(String toEmail, String code) {
        String body = "Xin chào,\n\nMã xác thực tài khoản VietMate của bạn là: " + code
                + "\n\nMã này có hiệu lực trong vòng 15 phút. Vui lòng không chia sẻ mã này với bất kỳ ai."
                + "\n\nTrân trọng,\nĐội ngũ VietMate";
        boolean sent = send(toEmail, "VietMate - Mã xác thực tài khoản: " + code, body);
        if (!sent) {
            // Development without SMTP: the code is only printed here so that sign-up can still be tested.
            log.warn("[DEV] Email verification code for {}: {} (valid 15 minutes)", toEmail, code);
        }
        return sent;
    }

    @Override
    public void sendSimpleEmail(String toEmail, String subject, String body) {
        send(toEmail, subject, body);
    }

    @Override
    public boolean send(String toEmail, String subject, String body) {
        if (toEmail == null || toEmail.isBlank()) {
            log.warn("Email '{}' not sent: no recipient", subject);
            return false;
        }
        if (!isConfigured()) {
            log.info("SMTP is not configured (MAIL_USERNAME / MAIL_PASSWORD); email '{}' to {} not sent", subject, toEmail);
            return false;
        }
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(mailFrom);
            message.setTo(toEmail);
            message.setSubject(subject);
            message.setText(body);
            mailSender.send(message);
            log.info("Email '{}' sent to {}", subject, toEmail);
            return true;
        } catch (MailException e) {
            // Wrong App Password, blocked port, Gmail quota ...
            log.error("Email '{}' to {} failed: {}", subject, toEmail, e.getMessage());
            return false;
        }
    }

    @Override
    public void sendPasswordResetEmail(String toEmail, String resetLink) {
        String body = "Xin chào,\n\nChúng tôi nhận được yêu cầu đặt lại mật khẩu cho tài khoản VietMate của bạn.\n"
                + "Vui lòng nhấp vào liên kết dưới đây để tạo mật khẩu mới:\n" + resetLink + "\n\n"
                + "Liên kết này có hiệu lực trong vòng 30 phút. Nếu bạn không gửi yêu cầu này, vui lòng bỏ qua email.\n\n"
                + "Trân trọng,\nĐội ngũ VietMate";
        boolean sent = send(toEmail, "VietMate - Yêu cầu đặt lại mật khẩu", body);
        if (!sent) {
            // Development without SMTP: the link is only printed here so that UC005 can still be tested.
            log.warn("[DEV] Password reset link for {}: {} (valid 30 minutes)", toEmail, resetLink);
        }
    }
}
