package com.vietmate.admin.controller;

import com.vietmate.admin.service.AdminRuleException;
import com.vietmate.admin.dto.AdminViews;
import com.vietmate.admin.entity.ReportStatus;
import com.vietmate.admin.service.AdminUserService;
import com.vietmate.admin.service.ViolationReportService;
import com.vietmate.advertising.service.AdvertisingAdminService;
import com.vietmate.member.service.CurrentUserService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;

/**
 * SCR-38 Admin Dashboard and SCR-39 User Accounts (FE-08). Owner: Tỉnh.
 * /admin/** needs ROLE_ADMIN (SecurityConfig) and every admin service checks the role again.
 */
@Controller
@RequestMapping("/admin")
public class AdminController {

    private static final int DASHBOARD_REPORTS = 5;

    private final AdminUserService adminUserService;
    private final CurrentUserService currentUserService;
    private final ViolationReportService violationReportService;

    private final AdvertisingAdminService advertisingService;

    public AdminController(AdminUserService adminUserService, CurrentUserService currentUserService,
                           ViolationReportService violationReportService, AdvertisingAdminService advertisingService) {
        this.adminUserService = adminUserService;
        this.currentUserService = currentUserService;
        this.violationReportService = violationReportService;
        this.advertisingService = advertisingService;
    }

    @GetMapping
    public String dashboard(@RequestParam(defaultValue = "30") int days, Model model) {
        var stats = adminUserService.dashboard();
        model.addAttribute("stats", stats);
        var growth = adminUserService.growth(days);
        model.addAttribute("growth", growth);
        model.addAttribute("usersPeak", peak(growth.users()));
        model.addAttribute("tripsPeak", peak(growth.trips()));
        model.addAttribute("adTodo", advertisingService.todo());
        // tallest bar of the two status charts
        model.addAttribute("userMax", stats.usersByStatus().values().stream().mapToLong(Long::longValue).max().orElse(0));
        model.addAttribute("tripMax", stats.tripsByStatus().values().stream().mapToLong(Long::longValue).max().orElse(0));
        // waiting reports, as in the mockup "Bảng điều khiển Admin"
        model.addAttribute("pendingReports", violationReportService.search(ReportStatus.PENDING, null, 0)
                .getContent().stream().limit(DASHBOARD_REPORTS).toList());
        model.addAttribute("active", "dashboard");
        return "admin/admin-dashboard";
    }

    @GetMapping("/analytics")
    public String analytics(@RequestParam(defaultValue = "30") int days, Model model) {
        model.addAttribute("report", adminUserService.analytics(days));
        model.addAttribute("active", "analytics");
        return "admin/analytics";
    }

    private static long peak(List<AdminViews.DayCount> days) {
        return days.stream().mapToLong(AdminViews.DayCount::count).max().orElse(0);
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

    /**
     * SCR-40 is not part of the use case list (recommended trips are moderated through violation reports, UC126 –
     * UC128). The old mockup with invented numbers is no longer served; the template file is kept.
     */
    @GetMapping("/recommended-trips")
    public String recommendedTrips() {
        return "redirect:/admin";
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
