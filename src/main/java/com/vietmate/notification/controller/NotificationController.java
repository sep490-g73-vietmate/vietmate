package com.vietmate.notification.controller;

import com.vietmate.member.service.CurrentUserService;
import com.vietmate.notification.service.NotificationService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Notification center (UC018).
 */
@Controller
public class NotificationController {

    private final NotificationService notificationService;
    private final CurrentUserService currentUserService;

    public NotificationController(NotificationService notificationService, CurrentUserService currentUserService) {
        this.notificationService = notificationService;
        this.currentUserService = currentUserService;
    }

    @GetMapping("/notifications")
    public String notifications(Authentication auth, @RequestParam(defaultValue = "0") int page, Model model) {
        Long userId = currentUserService.requireUserId(auth.getName());
        model.addAttribute("notificationPage", notificationService.list(userId, page));
        model.addAttribute("unreadCount", notificationService.countUnread(userId));
        return "notification/notifications";
    }

    @PostMapping("/notifications/{notificationId}/read")
    public String markRead(@PathVariable Long notificationId, Authentication auth,
                           @RequestParam(defaultValue = "0") int page, RedirectAttributes redirectAttributes) {
        notificationService.markRead(currentUserService.requireUserId(auth.getName()), notificationId);
        redirectAttributes.addFlashAttribute("successMessage", "Đã đánh dấu thông báo là đã đọc.");
        return "redirect:/notifications?page=" + Math.max(page, 0);
    }

    @PostMapping("/notifications/read-all")
    public String markAllRead(Authentication auth, @RequestParam(defaultValue = "0") int page,
                              RedirectAttributes redirectAttributes) {
        int updated = notificationService.markAllRead(currentUserService.requireUserId(auth.getName()));
        redirectAttributes.addFlashAttribute("successMessage",
                updated > 0 ? "Đã đánh dấu tất cả thông báo là đã đọc." : "Bạn không có thông báo chưa đọc.");
        return "redirect:/notifications?page=" + Math.max(page, 0);
    }
}
