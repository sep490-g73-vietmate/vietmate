package com.vietmate.common.mail;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
public class EmailServiceImpl implements EmailService {

    private static final Logger log = LoggerFactory.getLogger(EmailServiceImpl.class);

    private final JavaMailSender mailSender;

    @org.springframework.beans.factory.annotation.Value("${spring.mail.username:}")
    private String mailFrom;

    public EmailServiceImpl(@Autowired(required = false) JavaMailSender mailSender) {
        this.mailSender = mailSender;
    }

    @Override
    public void sendVerificationEmail(String toEmail, String code) {
        // Luôn in mã ra console ở môi trường dev để dễ dàng kiểm thử
        System.out.println("=============================================================");
        System.out.println("[VIETMATE EMAIL SERVICE]");
        System.out.println("Gửi tới: " + toEmail);
        System.out.println("Mã xác thực email (OTP): " + code);
        System.out.println("Hiệu lực: 15 phút");
        System.out.println("=============================================================");

        if (mailSender != null && mailFrom != null && !mailFrom.isBlank()) {
            try {
                SimpleMailMessage message = new SimpleMailMessage();
                message.setFrom(mailFrom);
                message.setTo(toEmail);
                message.setSubject("VietMate - Mã xác thực tài khoản: " + code);
                message.setText("Xin chào,\n\nMã xác thực tài khoản VietMate của bạn là: " + code +
                        "\n\nMã này có hiệu lực trong vòng 15 phút. Vui lòng không chia sẻ mã này với bất kỳ ai.\n\nTrân trọng,\nĐội ngũ VietMate");
                mailSender.send(message);
                log.info("Đã gửi email xác thực thành công qua SMTP tới {}", toEmail);
            } catch (Exception e) {
                log.warn("Không thể gửi email qua SMTP: {}. Mã xác thực đã được in tại console.", e.getMessage());
            }
        }
    }

    @Override
    public void sendPasswordResetEmail(String toEmail, String resetLink) {
        // Luôn in liên kết ra console ở môi trường dev để dễ dàng kiểm thử
        System.out.println("=============================================================");
        System.out.println("[VIETMATE EMAIL SERVICE - ĐẶT LẠI MẬT KHẨU]");
        System.out.println("Gửi tới: " + toEmail);
        System.out.println("Liên kết đặt lại mật khẩu: " + resetLink);
        System.out.println("Hiệu lực: 30 phút");
        System.out.println("=============================================================");

        if (mailSender != null && mailFrom != null && !mailFrom.isBlank()) {
            try {
                SimpleMailMessage message = new SimpleMailMessage();
                message.setFrom(mailFrom);
                message.setTo(toEmail);
                message.setSubject("VietMate - Yêu cầu đặt lại mật khẩu");
                message.setText("Xin chào,\n\nChúng tôi nhận được yêu cầu đặt lại mật khẩu cho tài khoản VietMate của bạn.\n" +
                        "Vui lòng nhấp vào liên kết dưới đây để tạo mật khẩu mới:\n" +
                        resetLink + "\n\n" +
                        "Liên kết này có hiệu lực trong vòng 30 phút. Nếu bạn không gửi yêu cầu này, vui lòng bỏ qua email.\n\n" +
                        "Trân trọng,\nĐội ngũ VietMate");
                mailSender.send(message);
                log.info("Đã gửi email đặt lại mật khẩu qua SMTP tới {}", toEmail);
            } catch (Exception e) {
                log.warn("Không thể gửi email qua SMTP: {}. Liên kết đã được in tại console.", e.getMessage());
            }
        }
    }
}
