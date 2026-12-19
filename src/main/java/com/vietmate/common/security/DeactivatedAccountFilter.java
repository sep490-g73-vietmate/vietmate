package com.vietmate.common.security;

import com.vietmate.account.entity.User;
import com.vietmate.account.entity.UserStatus;
import com.vietmate.account.repository.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Optional;

/**
 * Enforces live account status on every authenticated request:
 * - DEF-61: Immediately logs out an account locked by Admin.
 * - DEF-72: Immediately logs out other sessions after a password change or reset.
 * - UC016: Keeps DEACTIVATED accounts restricted to /reactivate.
 */
@Component
public class DeactivatedAccountFilter extends OncePerRequestFilter {

    public static final String SESSION_PWD_FP = "VM_PWD_FP";

    private UserRepository userRepository;

    @Autowired(required = false)
    public void setUserRepository(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && auth.getName() != null && !"anonymousUser".equals(auth.getName())) {
            String path = relativePath(request);
            if (isStaticAsset(path)) {
                filterChain.doFilter(request, response);
                return;
            }

            if (userRepository != null && !path.equals("/logout")) {
                Optional<User> userOpt = userRepository.findByEmail(auth.getName().toLowerCase());
                if (userOpt.isPresent()) {
                    User user = userOpt.get();
                    // DEF-61: account locked by Admin -> kick out immediately
                    if (user.getStatus() == UserStatus.LOCKED) {
                        forceSignOut(request, response, "/sign-in?error=banned");
                        return;
                    }
                    // DEF-72: password changed or reset on another device -> invalidate stale sessions
                    HttpSession session = request.getSession(false);
                    if (session != null && user.getPasswordHash() != null) {
                        Object storedFp = session.getAttribute(SESSION_PWD_FP);
                        if (storedFp == null) {
                            session.setAttribute(SESSION_PWD_FP, user.getPasswordHash());
                        } else if (!user.getPasswordHash().equals(storedFp)) {
                            forceSignOut(request, response, "/sign-in?expired=password");
                            return;
                        }
                    }
                }
            }

            boolean isDeactivated = auth.getAuthorities().stream()
                    .anyMatch(a -> a.getAuthority().equals("ROLE_DEACTIVATED"));
            if (isDeactivated) {
                boolean allowed = path.startsWith("/reactivate") || path.equals("/logout");
                if (!allowed) {
                    response.sendRedirect(request.getContextPath() + "/reactivate");
                    return;
                }
            }
        }

        filterChain.doFilter(request, response);
    }

    private void forceSignOut(HttpServletRequest request, HttpServletResponse response, String redirectPath) throws IOException {
        SecurityContextHolder.clearContext();
        HttpSession session = request.getSession(false);
        if (session != null) {
            try {
                session.invalidate();
            } catch (IllegalStateException ignored) {
            }
        }
        Cookie rm = new Cookie("remember-me", "");
        rm.setPath(request.getContextPath().isEmpty() ? "/" : request.getContextPath());
        rm.setMaxAge(0);
        rm.setHttpOnly(true);
        response.addCookie(rm);

        if ("XMLHttpRequest".equalsIgnoreCase(request.getHeader("X-Requested-With"))
                || relativePath(request).startsWith("/api/")
                || relativePath(request).startsWith("/notifications/api/")) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }
        response.sendRedirect(request.getContextPath() + redirectPath);
    }

    private static String relativePath(HttpServletRequest request) {
        String path = request.getRequestURI();
        String contextPath = request.getContextPath();
        if (contextPath != null && !contextPath.isEmpty() && path.startsWith(contextPath)) {
            return path.substring(contextPath.length());
        }
        return path;
    }

    private static boolean isStaticAsset(String path) {
        return path.startsWith("/css/")
                || path.startsWith("/js/")
                || path.startsWith("/images/")
                || path.startsWith("/img/")
                || path.startsWith("/uploads/")
                || path.equals("/favicon.ico");
    }
}
