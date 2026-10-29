package com.vietmate.common.security;

import com.vietmate.account.entity.UserStatus;
import com.vietmate.account.repository.UserRepository;
import java.util.Optional;
import com.vietmate.account.entity.User;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.LocalDateTime;

@Component
public class CustomAuthenticationSuccessHandler implements AuthenticationSuccessHandler {

    private final UserRepository userRepository;

    public CustomAuthenticationSuccessHandler(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request,
                                        HttpServletResponse response,
                                        Authentication authentication) throws IOException, ServletException {
        // Reset failed login count and record last login timestamp
        String email = authentication.getName();
        if (email != null) {
            userRepository.findByEmail(email.toLowerCase()).ifPresent(user -> {
                user.setFailedLoginCount(0);
                user.setLockUntil(null);
                user.setLastLoginAt(LocalDateTime.now());
                userRepository.save(user);
            });
        }

        // BR-06: USER (TRAVELER) -> /dashboard, ADMIN -> /admin
        boolean isAdmin = authentication.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));

        if (isAdmin) {
            response.sendRedirect(request.getContextPath() + "/admin");
        } else {
            response.sendRedirect(request.getContextPath() + "/dashboard");
        }
    }
}
