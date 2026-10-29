package com.vietmate.account.service.impl;

import com.vietmate.account.entity.User;
import com.vietmate.account.service.IdVerificationNotifier;
import com.vietmate.common.mail.EmailService;
import org.springframework.stereotype.Component;

/**
 * Sends the ID review result by email (Email Service actor of UC124, UC125).
 * TODO: also create an in-app notification (UC018) once the shared notification service (Week08 task 2.11) is merged.
 */
@Component
public class EmailIdVerificationNotifier implements IdVerificationNotifier {

    private final EmailService emailService;

    public EmailIdVerificationNotifier(EmailService emailService) {
        this.emailService = emailService;
    }

    @Override
    public void approved(User user) {
        emailService.sendSimpleEmail(user.getEmail(), "VietMate - Tài khoản đã được xác minh",
                "Xin chào " + user.getFullName() + ",\n\nYêu cầu xác minh danh tính của bạn đã được duyệt. "
                        + "Giờ bạn có thể công khai chuyến đi để tìm bạn đồng hành.\n\nẢnh CCCD và ảnh chân dung đã được xóa khỏi hệ thống."
                        + "\n\nTrân trọng,\nĐội ngũ VietMate");
    }

    @Override
    public void rejected(User user, String reason) {
        emailService.sendSimpleEmail(user.getEmail(), "VietMate - Yêu cầu xác minh chưa được duyệt",
                "Xin chào " + user.getFullName() + ",\n\nYêu cầu xác minh danh tính của bạn chưa được duyệt.\nLý do: " + reason
                        + "\n\nẢnh đã gửi đã được xóa khỏi hệ thống. Bạn có thể gửi lại yêu cầu mới trong trang Xác minh tài khoản."
                        + "\n\nTrân trọng,\nĐội ngũ VietMate");
    }
}
