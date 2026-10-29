package com.vietmate.notification.web;

import com.vietmate.member.service.CurrentUserService;
import com.vietmate.notification.service.NotificationService;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/** Puts the unread count into every page so the bell in the header (layout/main) shows the real number. */
@ControllerAdvice(annotations = org.springframework.stereotype.Controller.class)
public class NotificationBadgeAdvice {

    private final NotificationService notificationService;
    private final CurrentUserService currentUserService;

    public NotificationBadgeAdvice(NotificationService notificationService, CurrentUserService currentUserService) {
        this.notificationService = notificationService;
        this.currentUserService = currentUserService;
    }

    @ModelAttribute("unreadNotifications")
    public long unreadNotifications() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
            return 0;
        }
        try {
            return notificationService.countUnread(currentUserService.requireUserId(auth.getName()));
        } catch (RuntimeException e) {
            return 0;   // never break a page because of the badge
        }
    }
}
