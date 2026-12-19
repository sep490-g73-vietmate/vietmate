package com.vietmate.notification.controller;

import com.vietmate.member.service.CurrentUserService;
import com.vietmate.notification.entity.Notification;
import com.vietmate.notification.service.NotificationService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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

    @GetMapping("/notifications/{notificationId}/open")
    public String openAndMarkRead(@PathVariable Long notificationId,
                                  @RequestParam(required = false) String next,
                                  Authentication auth) {
        Long userId = currentUserService.requireUserId(auth.getName());
        notificationService.markRead(userId, notificationId);
        if (next != null && next.startsWith("/") && !next.startsWith("//") && !next.contains("\\")) {
            return "redirect:" + next;
        }
        return "redirect:/notifications";
    }

    @GetMapping("/notifications/api/recent")
    @ResponseBody
    public Map<String, Object> recentJson(Authentication auth) {
        Long userId = currentUserService.requireUserId(auth.getName());
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy");
        List<Notification> recent = notificationService.list(userId, 0).getContent();
        List<Map<String, Object>> items = recent.stream().limit(6).map(n -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", n.getId());
            row.put("title", n.getTitle() != null ? n.getTitle() : "Thông báo VietMate");
            row.put("content", n.getContent() != null ? n.getContent() : "");
            row.put("link", n.getLink());
            row.put("read", n.isRead());
            row.put("createdAt", n.getCreatedAt() != null ? n.getCreatedAt().format(fmt) : "");
            return row;
        }).toList();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("unreadCount", notificationService.countUnread(userId));
        payload.put("items", items);
        return payload;
    }
}
