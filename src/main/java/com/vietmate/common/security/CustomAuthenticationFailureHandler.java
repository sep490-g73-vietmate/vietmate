package com.vietmate.common.security;

import com.vietmate.account.entity.User;
import com.vietmate.account.repository.UserRepository;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;

@Component
public class CustomAuthenticationFailureHandler implements AuthenticationFailureHandler {

    private final UserRepository userRepository;

    public CustomAuthenticationFailureHandler(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    public void onAuthenticationFailure(HttpServletRequest request,
                                        HttpServletResponse response,
                                        AuthenticationException exception) throws IOException, ServletException {
        String email = request.getParameter("username"); // Field 'username' holds the email
        String targetUrl = request.getContextPath() + "/sign-in?error=";

        Throwable actualException = exception;
        if (actualException.getCause() instanceof AuthenticationException) {
            actualException = actualException.getCause();
        }

        // Xử lý tài khoản chưa kích hoạt hoặc bị khóa
        if (actualException instanceof DisabledException) {
            String msg = actualException.getMessage();
            if (msg != null && msg.startsWith("UNVERIFIED:")) {
                String unverifiedEmail = msg.substring("UNVERIFIED:".length());
                targetUrl += "unverified&email=" + URLEncoder.encode(unverifiedEmail, StandardCharsets.UTF_8);
                response.sendRedirect(targetUrl);
                return;
            } else if (msg != null && msg.startsWith("BANNED:")) {
                targetUrl += "banned";
                response.sendRedirect(targetUrl);
                return;
            }
        }

        // Xử lý tài khoản bị tạm khóa do nhập sai nhiều lần
        if (actualException instanceof LockedException) {
            targetUrl += "locked";
            response.sendRedirect(targetUrl);
            return;
        }

        // Đăng nhập sai mật khẩu: tăng failed_login_count và khóa 15 phút nếu >= 5 lần
        if (email != null && !email.trim().isEmpty()) {
            String normalizedEmail = email.trim().toLowerCase();
            userRepository.findByEmail(normalizedEmail).ifPresent(user -> {
                LocalDateTime now = LocalDateTime.now();
                if (user.getLockUntil() != null) {
                    if (user.getLockUntil().isAfter(now)) {
                        return;   // still blocked: a wrong password during the block does not extend it
                    }
                    // DEF-88: the 15-minute block is over, so the user gets 5 new tries
                    user.setLockUntil(null);
                    user.setFailedLoginCount(0);
                }
                int failed = user.getFailedLoginCount() + 1;
                user.setFailedLoginCount(failed);
                if (failed >= 5) {
                    user.setLockUntil(LocalDateTime.now().plusMinutes(15));
                }
                userRepository.save(user);
            });

            // Nếu vừa bị khóa sau lần này
            boolean isNowLocked = userRepository.findByEmail(normalizedEmail)
                    .map(u -> u.getLockUntil() != null && u.getLockUntil().isAfter(LocalDateTime.now()))
                    .orElse(false);

            if (isNowLocked) {
                targetUrl += "locked";
                response.sendRedirect(targetUrl);
                return;
            }
        }

        // Thông báo lỗi chung: không tiết lộ email có tồn tại hay không (BR-07)
        targetUrl += "bad_credentials";
        response.sendRedirect(targetUrl);
    }
}
