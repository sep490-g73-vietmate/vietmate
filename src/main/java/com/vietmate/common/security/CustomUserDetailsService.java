package com.vietmate.common.security;

import com.vietmate.account.entity.User;
import com.vietmate.account.entity.UserStatus;
import com.vietmate.account.repository.UserRepository;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Collections;

@Service
public class CustomUserDetailsService implements UserDetailsService {

    private final UserRepository userRepository;

    public CustomUserDetailsService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        if (email == null || email.trim().isEmpty()) {
            throw new UsernameNotFoundException("Email hoặc mật khẩu không chính xác. Vui lòng kiểm tra lại.");
        }

        String normalizedEmail = email.trim().toLowerCase();
        User user = userRepository.findByEmail(normalizedEmail)
                .orElseThrow(() -> new UsernameNotFoundException("Email hoặc mật khẩu không chính xác. Vui lòng kiểm tra lại."));

        // Kiểm tra khóa tạm thời do brute-force (nhập sai quá 5 lần)
        if (user.getLockUntil() != null) {
            if (user.getLockUntil().isAfter(LocalDateTime.now())) {
                throw new LockedException("Tài khoản đang bị tạm khóa 15 phút do nhập sai mật khẩu quá 5 lần.");
            } else {
                // Tự động mở khóa khi đã qua thời gian khóa
                user.setLockUntil(null);
                user.setFailedLoginCount(0);
                userRepository.save(user);
            }
        }

        // Chặn tài khoản BANNED / LOCKED (BR-07)
        if (user.getStatus() == UserStatus.LOCKED) {
            throw new DisabledException("BANNED:Tài khoản của bạn đã bị khóa. Vui lòng liên hệ quản trị viên.");
        }

        // Chặn tài khoản chưa xác thực email (BR-03 & BR-07)
        if (!user.isEmailVerified()) {
            throw new DisabledException("UNVERIFIED:" + user.getEmail());
        }

        String role = user.getStatus() == UserStatus.DEACTIVATED ? "ROLE_DEACTIVATED" : ("ROLE_" + user.getRole().name());

        return new org.springframework.security.core.userdetails.User(
                user.getEmail(),
                user.getPasswordHash(),
                true,
                true,
                true,
                true,
                Collections.singletonList(new SimpleGrantedAuthority(role))
        );
    }
}
