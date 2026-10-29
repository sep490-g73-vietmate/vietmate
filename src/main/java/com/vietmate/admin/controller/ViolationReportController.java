package com.vietmate.admin.controller;

import com.vietmate.admin.entity.ReportAction;
import com.vietmate.admin.entity.ReportStatus;
import com.vietmate.admin.entity.ReportTargetType;
import com.vietmate.admin.service.AdminRuleException;
import com.vietmate.admin.service.ViolationReportService;
import com.vietmate.member.service.CurrentUserService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** SCR-41 Violation Reports (FE-08). Owner: Tỉnh. */
@Controller
@RequestMapping("/admin/reports")
public class ViolationReportController {

    private final ViolationReportService reportService;
    private final CurrentUserService currentUserService;

    public ViolationReportController(ViolationReportService reportService, CurrentUserService currentUserService) {
        this.reportService = reportService;
        this.currentUserService = currentUserService;
    }

    @GetMapping
    public String list(@RequestParam(required = false) ReportStatus status, @RequestParam(required = false) ReportTargetType type,
                       @RequestParam(defaultValue = "0") int page, @RequestParam(required = false) String all, Model model) {
        // Pending reports first: they are what the Admin has to work on.
        ReportStatus shown = status == null && all == null ? ReportStatus.PENDING : status;
        model.addAttribute("reports", reportService.search(shown, type, page));
        model.addAttribute("status", shown);
        model.addAttribute("type", type);
        model.addAttribute("statuses", ReportStatus.values());
        model.addAttribute("types", ReportTargetType.values());
        model.addAttribute("active", "reports");
        return "admin/report-list";
    }

    @GetMapping("/{id}")
    public String detail(@PathVariable Long id, Model model) {
        model.addAttribute("r", reportService.detail(id));
        model.addAttribute("active", "reports");
        return "admin/report-detail";
    }

    @PostMapping("/{id}/handle")
    public String handle(@PathVariable Long id, @RequestParam ReportAction action, @RequestParam(required = false) String note,
                         Authentication auth, RedirectAttributes ra) {
        Long adminId = currentUserService.requireUserId(auth.getName());
        try {
            reportService.handle(id, adminId, action, note);
            ra.addFlashAttribute("successMessage", action == ReportAction.NONE ? "Đã bỏ qua báo cáo." : "Đã xử lý báo cáo.");
            return "redirect:/admin/reports";
        } catch (AdminRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
            return "redirect:/admin/reports/" + id;
        }
    }
}
