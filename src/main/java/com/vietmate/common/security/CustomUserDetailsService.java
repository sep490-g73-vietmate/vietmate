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

/**
 * Loads credentials for Spring Security. Account status checks (LOCKED, UNVERIFIED, brute-force lock)
 * are performed in {@link #verifyPostAuthenticationStatus(UserDetails)} AFTER password verification
 * so wrong passwords never reveal whether an account exists, is locked, or is unverified (DEF-73).
 */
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

    /**
     * Post-authentication check executed only after the password has matched (DEF-73).
     */
    public void verifyPostAuthenticationStatus(UserDetails userDetails) {
        if (userDetails == null || userDetails.getUsername() == null) {
            return;
        }
        User user = userRepository.findByEmail(userDetails.getUsername().toLowerCase()).orElse(null);
        if (user == null) {
            return;
        }
        if (user.getLockUntil() != null) {
            if (user.getLockUntil().isAfter(LocalDateTime.now())) {
                throw new LockedException("Tài khoản đang bị tạm khóa 15 phút do nhập sai mật khẩu quá 5 lần.");
            } else {
                user.setLockUntil(null);
                user.setFailedLoginCount(0);
                userRepository.save(user);
            }
        }
        if (user.getStatus() == UserStatus.LOCKED) {
            throw new DisabledException("BANNED:Tài khoản của bạn đã bị khóa. Vui lòng liên hệ quản trị viên.");
        }
        if (!user.isEmailVerified()) {
            throw new DisabledException("UNVERIFIED:" + user.getEmail());
        }
    }
}
