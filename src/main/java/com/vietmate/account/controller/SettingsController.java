package com.vietmate.account.controller;

import com.vietmate.account.dto.NotificationSettingsForm;
import com.vietmate.account.dto.PrivacySettingsForm;
import com.vietmate.account.entity.InvitePermission;
import com.vietmate.account.entity.ProfileVisibility;
import com.vietmate.account.service.UserSettingsService;
import com.vietmate.member.service.CurrentUserService;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** UC014 Privacy settings and UC015 Notification settings (task 2.12). Owner of these pages: Tỉnh. */
@Controller
@RequestMapping("/settings")
public class SettingsController {

    private final UserSettingsService settingsService;
    private final CurrentUserService currentUserService;

    public SettingsController(UserSettingsService settingsService, CurrentUserService currentUserService) {
        this.settingsService = settingsService;
        this.currentUserService = currentUserService;
    }

    @GetMapping
    public String settings(@RequestParam(defaultValue = "privacy") String tab, Authentication auth, Model model) {
        Long userId = currentUserService.requireUserId(auth.getName());
        if (!model.containsAttribute("privacy")) {
            model.addAttribute("privacy", settingsService.privacyForm(userId));
        }
        if (!model.containsAttribute("notifications")) {
            model.addAttribute("notifications", settingsService.notificationForm(userId));
        }
        return page("notifications".equals(tab) ? "notifications" : "privacy", model);
    }

    @PostMapping("/privacy")
    public String savePrivacy(@Valid @ModelAttribute("privacy") PrivacySettingsForm form, BindingResult result,
                              Authentication auth, Model model, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        if (result.hasErrors()) {
            model.addAttribute("notifications", settingsService.notificationForm(userId));
            return page("privacy", model);
        }
        settingsService.updatePrivacy(userId, form);
        ra.addFlashAttribute("successMessage", "Đã lưu cài đặt quyền riêng tư.");
        return "redirect:/settings?tab=privacy";
    }

    @PostMapping("/notifications")
    public String saveNotifications(@ModelAttribute("notifications") NotificationSettingsForm form,
                                    Authentication auth, RedirectAttributes ra) {
        settingsService.updateNotifications(currentUserService.requireUserId(auth.getName()), form);
        ra.addFlashAttribute("successMessage", "Đã lưu cài đặt thông báo.");
        return "redirect:/settings?tab=notifications";
    }

    private static String page(String tab, Model model) {
        model.addAttribute("tab", tab);
        model.addAttribute("visibilities", ProfileVisibility.values());
        model.addAttribute("invitePermissions", InvitePermission.values());
        return "account/settings";
    }
}
