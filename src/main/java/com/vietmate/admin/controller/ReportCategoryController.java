package com.vietmate.admin.controller;

import com.vietmate.admin.dto.CategoryForm;
import com.vietmate.admin.service.AdminRuleException;
import com.vietmate.admin.service.ReportCategoryService;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** SCR-42 Report Categories (FE-08). Owner: Tỉnh. */
@Controller
@RequestMapping("/admin/report-categories")
public class ReportCategoryController {

    private final ReportCategoryService categoryService;

    public ReportCategoryController(ReportCategoryService categoryService) {
        this.categoryService = categoryService;
    }

    @GetMapping
    public String list(@RequestParam(required = false) Long edit, Model model) {
        if (!model.containsAttribute("form")) {
            model.addAttribute("form", edit == null ? new CategoryForm() : categoryService.form(edit));
        }
        model.addAttribute("editId", edit);
        return page(model);
    }

    @PostMapping
    public String create(@Valid @ModelAttribute("form") CategoryForm form, BindingResult result, Model model, RedirectAttributes ra) {
        if (!result.hasErrors()) {
            try {
                categoryService.create(form);
                ra.addFlashAttribute("successMessage", "Đã thêm danh mục.");
                return "redirect:/admin/report-categories";
            } catch (AdminRuleException e) {
                model.addAttribute("errorMessage", e.getMessage());
            }
        }
        return page(model);
    }

    @PostMapping("/{id}")
    public String update(@PathVariable Long id, @Valid @ModelAttribute("form") CategoryForm form, BindingResult result,
                         Model model, RedirectAttributes ra) {
        if (!result.hasErrors()) {
            try {
                categoryService.update(id, form);
                ra.addFlashAttribute("successMessage", "Đã lưu danh mục.");
                return "redirect:/admin/report-categories";
            } catch (AdminRuleException e) {
                model.addAttribute("errorMessage", e.getMessage());
            }
        }
        model.addAttribute("editId", id);
        return page(model);
    }

    @PostMapping("/{id}/visibility")
    public String visibility(@PathVariable Long id, @RequestParam boolean visible, RedirectAttributes ra) {
        categoryService.setVisible(id, visible);
        ra.addFlashAttribute("successMessage", visible ? "Đã hiện lại danh mục." : "Đã ẩn danh mục.");
        return "redirect:/admin/report-categories";
    }

    @PostMapping("/{id}/delete")
    public String delete(@PathVariable Long id, RedirectAttributes ra) {
        try {
            categoryService.delete(id);
            ra.addFlashAttribute("successMessage", "Đã xóa danh mục.");
        } catch (AdminRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/admin/report-categories";
    }

    private String page(Model model) {
        model.addAttribute("categories", categoryService.list());
        model.addAttribute("active", "categories");
        return "admin/category-list";
    }
}
