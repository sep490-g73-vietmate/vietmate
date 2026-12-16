package com.vietmate.common.security;

import com.vietmate.account.repository.UserRepository;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;
import org.springframework.security.web.savedrequest.RequestCache;
import org.springframework.security.web.savedrequest.SavedRequest;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.LocalDateTime;

@Component
public class CustomAuthenticationSuccessHandler implements AuthenticationSuccessHandler {

    private final UserRepository userRepository;
    private final RequestCache requestCache = new HttpSessionRequestCache();

    public CustomAuthenticationSuccessHandler(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request,
                                        HttpServletResponse response,
                                        Authentication authentication) throws IOException, ServletException {
        // Reset failed login count, record last login timestamp, and stamp session password fingerprint (DEF-72)
        String email = authentication.getName();
        if (email != null) {
            userRepository.findByEmail(email.toLowerCase()).ifPresent(user -> {
                user.setFailedLoginCount(0);
                user.setLockUntil(null);
                user.setLastLoginAt(LocalDateTime.now());
                userRepository.save(user);
                if (user.getPasswordHash() != null) {
                    request.getSession(true).setAttribute(DeactivatedAccountFilter.SESSION_PWD_FP, user.getPasswordHash());
                }
            });
        }

        // UC003 + DEF-85: return to the user's saved page, ignoring background/API/WebSocket endpoints
        SavedRequest saved = requestCache.getRequest(request, response);
        if (saved != null) {
            requestCache.removeRequest(request, response);
            String redirectUrl = saved.getRedirectUrl();
            if (isSafeUserPageRedirect(redirectUrl)) {
                response.sendRedirect(redirectUrl);
                return;
            }
        }

        // W10-3.16: TRAVELER -> home page (/), ADMIN -> /admin
        boolean isAdmin = authentication.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));

        if (isAdmin) {
            response.sendRedirect(request.getContextPath() + "/admin");
        } else {
            response.sendRedirect(request.getContextPath() + "/");
        }
    }

    static boolean isSafeUserPageRedirect(String redirectUrl) {
        if (redirectUrl == null || redirectUrl.isBlank()) {
            return false;
        }
        String path;
        try {
            path = java.net.URI.create(redirectUrl).getPath();
        } catch (IllegalArgumentException e) {
            return false;
        }
        if (path == null || path.isBlank()) {
            return false;
        }
        if (path.startsWith("/ws")
                || path.startsWith("/api/")
                || path.startsWith("/notifications/api/")
                || path.startsWith("/ads/")
                || path.startsWith("/map-tiles/")
                || path.startsWith("/actuator/")
                || path.startsWith("/error")
                || path.equals("/favicon.ico")
                || path.endsWith(".json")
                || path.endsWith(".js")
                || path.endsWith(".css")) {
            return false;
        }
        return true;
    }
}
