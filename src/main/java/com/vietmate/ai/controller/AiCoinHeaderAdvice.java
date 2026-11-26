package com.vietmate.ai.controller;

import com.vietmate.ai.service.AiCoinService;
import com.vietmate.member.service.CurrentUserService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * Injects {@code aiCoinBalance} into the view model for signed-in Travelers so the header badge
 * and AI action buttons always show the live coin balance (UC160).
 * Both services are looked up lazily: web slice tests (@WebMvcTest) load every @ControllerAdvice but
 * not the services, and the page must still render there, so a missing bean just hides the badge.
 */
@ControllerAdvice
public class AiCoinHeaderAdvice {

    private final ObjectProvider<AiCoinService> aiCoinService;
    private final ObjectProvider<CurrentUserService> currentUserService;

    public AiCoinHeaderAdvice(ObjectProvider<AiCoinService> aiCoinService,
                              ObjectProvider<CurrentUserService> currentUserService) {
        this.aiCoinService = aiCoinService;
        this.currentUserService = currentUserService;
    }

    @ModelAttribute("aiCoinBalance")
    public Integer aiCoinBalance(Authentication auth) {
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
            return null;
        }
        boolean isAdmin = auth.getAuthorities() != null && auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch("ROLE_ADMIN"::equals);
        AiCoinService coins = aiCoinService.getIfAvailable();
        CurrentUserService users = currentUserService.getIfAvailable();
        if (isAdmin || coins == null || users == null) {
            return null;
        }
        try {
            return coins.getBalance(users.requireUserId(auth.getName()));
        } catch (Exception ignored) {
            return null;
        }
    }
}
