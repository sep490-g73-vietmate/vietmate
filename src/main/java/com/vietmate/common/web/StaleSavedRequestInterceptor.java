package com.vietmate.common.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;
import org.springframework.security.web.savedrequest.RequestCache;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * DEF-35 (UC003): Spring Security keeps the protected page a guest asked for (for example the profile page
 * opened with Back after signing out) and sends the user there after the next sign-in, even when the guest
 * has moved on to public pages since. When a guest opens another public page with GET, that saved page is
 * dropped, so signing in from there lands on the home page. The account pages (sign in, register, e-mail
 * verification, password reset) are not registered here, so "invitation link → register → sign in → back to
 * the invitation" still works.
 */
public class StaleSavedRequestInterceptor implements HandlerInterceptor {

    private final RequestCache requestCache = new HttpSessionRequestCache();

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!"GET".equals(request.getMethod()) || request.getSession(false) == null) {
            return true;
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        boolean guest = auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken;
        if (guest && requestCache.getRequest(request, response) != null) {
            requestCache.removeRequest(request, response);
        }
        return true;
    }
}
