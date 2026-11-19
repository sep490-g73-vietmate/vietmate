package com.vietmate.common.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Guest-only pages (sign in, register, forgot password) send a signed-in user to their home page:
 * Admin → /admin, Traveler → the landing page /. The landing page is the Traveler's home page
 * before and after sign-in (W10-3.16); an Admin opening it goes to /admin. Only GET requests are redirected.
 */
public class SignedInRedirectInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        if (!"GET".equals(request.getMethod())) {
            return true;
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
            return true;
        }
        boolean admin = auth.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if (!admin && "/".equals(path)) {
            return true;
        }
        response.sendRedirect(request.getContextPath() + (admin ? "/admin" : "/"));
        return false;
    }
}
