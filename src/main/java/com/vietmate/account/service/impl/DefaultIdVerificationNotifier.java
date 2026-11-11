package com.vietmate.account.service.impl;

import com.vietmate.account.entity.User;
import com.vietmate.account.service.IdVerificationNotifier;
import com.vietmate.common.mail.EmailService;
import com.vietmate.notification.entity.NotificationType;
import com.vietmate.notification.service.NotificationService;
import org.springframework.stereotype.Component;

/** Tells the user the ID review result in the app (UC018) and by email (Email Service actor of UC124, UC125). */
@Component
public class DefaultIdVerificationNotifier implements IdVerificationNotifier {

    private static final String PAGE = "/id-verifications";

    private final EmailService emailService;
    private final NotificationService notificationService;

    public DefaultIdVerificationNotifier(EmailService emailService, NotificationService notificationService) {
        this.emailService = emailService;
        this.notificationService = notificationService;
    }

    @Override
    public void approved(User user) {
        notificationService.notify(user.getId(), NotificationType.VERIFICATION, "Tài khoản đã được xác minh",
                "Yêu cầu xác minh danh tính của bạn đã được duyệt. Giờ bạn có thể công khai chuyến đi.", PAGE);
        emailService.sendSimpleEmail(user.getEmail(), "VietMate - Tài khoản đã được xác minh",
                "Xin chào " + user.getFullName() + ",\n\nYêu cầu xác minh danh tính của bạn đã được duyệt. "
                        + "Giờ bạn có thể công khai chuyến đi để tìm bạn đồng hành.\n\nẢnh CCCD và ảnh chân dung đã được xóa khỏi hệ thống."
                        + "\n\nTrân trọng,\nĐội ngũ VietMate");
    }

    @Override
    public void rejected(User user, String reason) {
        notificationService.notify(user.getId(), NotificationType.VERIFICATION, "Yêu cầu xác minh chưa được duyệt",
                "Lý do: " + reason, PAGE);
        emailService.sendSimpleEmail(user.getEmail(), "VietMate - Yêu cầu xác minh chưa được duyệt",
                "Xin chào " + user.getFullName() + ",\n\nYêu cầu xác minh danh tính của bạn chưa được duyệt.\nLý do: " + reason
                        + "\n\nẢnh đã gửi đã được xóa khỏi hệ thống. Bạn có thể gửi lại yêu cầu mới trong trang Xác minh tài khoản."
                        + "\n\nTrân trọng,\nĐội ngũ VietMate");
    }
}
