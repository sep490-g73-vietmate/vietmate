package com.vietmate.admin.controller;

import com.vietmate.admin.service.AdminRuleException;
import com.vietmate.admin.service.AdminUserService;
import com.vietmate.member.service.CurrentUserService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * SCR-38 Admin Dashboard and SCR-39 User Accounts (FE-08). Owner: Tỉnh.
 * /admin/** needs ROLE_ADMIN (SecurityConfig) and every admin service checks the role again.
 */
@Controller
@RequestMapping("/admin")
public class AdminController {

    private final AdminUserService adminUserService;
    private final CurrentUserService currentUserService;

    public AdminController(AdminUserService adminUserService, CurrentUserService currentUserService) {
        this.adminUserService = adminUserService;
        this.currentUserService = currentUserService;
    }

    @GetMapping
    public String dashboard(Model model) {
        model.addAttribute("stats", adminUserService.dashboard());
        model.addAttribute("active", "dashboard");
        return "admin/admin-dashboard";
    }

    @GetMapping("/users")
    public String users(@RequestParam(required = false) String q, @RequestParam(required = false) String role,
                        @RequestParam(required = false) String status, @RequestParam(defaultValue = "0") int page,
                        Model model) {
        model.addAttribute("users", adminUserService.search(q, role, status, page));
        model.addAttribute("q", q);
        model.addAttribute("role", role);
        model.addAttribute("status", status);
        model.addAttribute("active", "users");
        return "admin/user-list";
    }

    @GetMapping("/users/{userId}")
    public String user(@PathVariable Long userId, Model model) {
        model.addAttribute("detail", adminUserService.detail(userId));
        model.addAttribute("active", "users");
        return "admin/user-detail";
    }

    @PostMapping("/users/{userId}/lock")
    public String lock(@PathVariable Long userId, @RequestParam(required = false) String reason,
                       Authentication auth, RedirectAttributes ra) {
        Long adminId = currentUserService.requireUserId(auth.getName());
        return run(userId, ra, "Đã khóa tài khoản.", () -> adminUserService.lock(adminId, userId, reason));
    }

    @PostMapping("/users/{userId}/unlock")
    public String unlock(@PathVariable Long userId, Authentication auth, RedirectAttributes ra) {
        Long adminId = currentUserService.requireUserId(auth.getName());
        return run(userId, ra, "Đã mở khóa tài khoản.", () -> adminUserService.unlock(adminId, userId));
    }

    /** SCR-40 is not part of the new use case list; the mockup page is kept until the team decides. */
    @GetMapping("/recommended-trips")
    public String recommendedTrips() {
        return "admin/recommended-trips";
    }

    private static String run(Long userId, RedirectAttributes ra, String success, Runnable action) {
        try {
            action.run();
            ra.addFlashAttribute("successMessage", success);
        } catch (AdminRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/admin/users/" + userId;
    }
}
