package com.vietmate.admin.controller;

import com.vietmate.admin.dto.ReportForm;
import com.vietmate.admin.entity.ReportTargetType;
import com.vietmate.admin.service.AdminRuleException;
import com.vietmate.admin.service.ReportCategoryService;
import com.vietmate.admin.service.ViolationReportService;
import com.vietmate.member.service.CurrentUserService;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * SCR-37 Report Violation (FE-08). Owner: Tỉnh.
 * Other pages link here with the target, e.g. /reports/new?type=TRIP&amp;id=12.
 */
@Controller
@RequestMapping("/reports")
public class ReportController {

    private final ViolationReportService reportService;
    private final ReportCategoryService categoryService;
    private final CurrentUserService currentUserService;

    public ReportController(ViolationReportService reportService, ReportCategoryService categoryService,
                            CurrentUserService currentUserService) {
        this.reportService = reportService;
        this.categoryService = categoryService;
        this.currentUserService = currentUserService;
    }

    @GetMapping("/new")
    public String reportViolation(@RequestParam ReportTargetType type, @RequestParam Long id, Authentication auth,
                                  Model model) {
        if (!model.containsAttribute("form")) {
            ReportForm form = new ReportForm();
            form.setTargetType(type);
            form.setTargetId(id);
            model.addAttribute("form", form);
        }
        return page(type, id, currentUserService.requireUserId(auth.getName()), model);
    }

    @PostMapping
    public String submit(@Valid @ModelAttribute("form") ReportForm form, BindingResult result, Authentication auth,
                         Model model, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        if (!result.hasErrors()) {
            try {
                reportService.submit(userId, form);
                ra.addFlashAttribute("successMessage", "Cảm ơn bạn. Báo cáo đã được gửi tới quản trị viên.");
                return "redirect:/reports/sent";
            } catch (AdminRuleException e) {
                model.addAttribute("errorMessage", e.getMessage());
            }
        }
        return page(form.getTargetType(), form.getTargetId(), userId, model);
    }

    @GetMapping("/sent")
    public String sent() {
        return "admin/report-sent";
    }

    private String page(ReportTargetType type, Long id, Long viewerId, Model model) {
        model.addAttribute("target", reportService.target(type, id, viewerId));
        model.addAttribute("categories", categoryService.active());
        return "admin/report-form";
    }
}
