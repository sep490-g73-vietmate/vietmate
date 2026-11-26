package com.vietmate.admin.service.impl;

import com.vietmate.admin.repository.AdminUserQuery.UserRow;
import com.vietmate.common.mail.EmailService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Emails about locking and unlocking an account (UC121, UC122, UC128; SRS API-06 "thông báo khóa / mở khóa tài khoản").
 * A failed email is only logged: the lock itself is never undone because of the mail server (GBR-06).
 */
@Component
public class AccountLockMailer {

    private static final Logger log = LoggerFactory.getLogger(AccountLockMailer.class);
    private final EmailService emailService;

    public AccountLockMailer(EmailService emailService) {
        this.emailService = emailService;
    }

    public void locked(UserRow user, String reason) {
        send(user, "Tài khoản VietMate của bạn đã bị khóa",
                "Xin chào " + user.getFullName() + ",\n\nTài khoản VietMate của bạn đã bị quản trị viên khóa.\nLý do: " + reason
                        + "\n\nKhi bị khóa, bạn không thể đăng nhập. Nếu cho rằng đây là nhầm lẫn, hãy trả lời email này để liên hệ quản trị viên.");
    }

    public void unlocked(UserRow user) {
        send(user, "Tài khoản VietMate của bạn đã được mở khóa",
                "Xin chào " + user.getFullName() + ",\n\nTài khoản VietMate của bạn đã được mở khóa. Bạn có thể đăng nhập lại như bình thường.");
    }

    private void send(UserRow user, String subject, String body) {
        try {
            if (user.getEmail() == null || !emailService.send(user.getEmail(), subject, body)) {
                log.warn("Account email '{}' to user {} was not sent", subject, user.getId());
            }
        } catch (RuntimeException e) {
            log.warn("Account email '{}' to user {} failed: {}", subject, user.getId(), e.toString());
        }
    }
}
