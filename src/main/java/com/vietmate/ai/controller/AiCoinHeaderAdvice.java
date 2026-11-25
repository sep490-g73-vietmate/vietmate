package com.vietmate.ai.controller;

import com.vietmate.ai.service.AiCoinService;
import com.vietmate.member.service.CurrentUserService;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * Injects {@code aiCoinBalance} into the view model for authenticated Travelers so the header badge
 * and AI action buttons always show the live coin balance.
 */
@ControllerAdvice
public class AiCoinHeaderAdvice {

    private final AiCoinService aiCoinService;
    private final CurrentUserService currentUserService;

    public AiCoinHeaderAdvice(AiCoinService aiCoinService, CurrentUserService currentUserService) {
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
        if (isAdmin) {
            return null;
        }
        try {
            Long userId = currentUserService.requireUserId(auth.getName());
            return aiCoinService.getBalance(userId);
        } catch (Exception ignored) {
            return null;
        }
    }
}
