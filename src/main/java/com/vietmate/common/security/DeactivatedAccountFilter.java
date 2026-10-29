package com.vietmate.common.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
public class DeactivatedAccountFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getName())) {
            boolean isDeactivated = auth.getAuthorities().stream()
                    .anyMatch(a -> a.getAuthority().equals("ROLE_DEACTIVATED"));

            if (isDeactivated) {
                String path = request.getRequestURI();
                String contextPath = request.getContextPath();
                if (contextPath != null && !contextPath.isEmpty() && path.startsWith(contextPath)) {
                    path = path.substring(contextPath.length());
                }

                boolean allowed = path.startsWith("/reactivate") ||
                        path.equals("/logout") ||
                        path.startsWith("/css/") ||
                        path.startsWith("/js/") ||
                        path.startsWith("/images/") ||
                        path.startsWith("/img/") ||
                        path.startsWith("/uploads/") ||
                        path.equals("/favicon.ico");

                if (!allowed) {
                    response.sendRedirect(contextPath + "/reactivate");
                    return;
                }
            }
        }

        filterChain.doFilter(request, response);
    }
}

