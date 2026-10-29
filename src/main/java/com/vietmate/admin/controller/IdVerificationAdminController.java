package com.vietmate.admin.controller;

import com.vietmate.account.dto.IdPhoto;
import com.vietmate.account.entity.IdPhotoKind;
import com.vietmate.account.service.IdVerificationService;
import com.vietmate.account.service.VerificationRuleException;
import com.vietmate.member.service.CurrentUserService;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.NoSuchElementException;

/**
 * SCR-43 ID Verification Requests – UC123 View, UC124 Approve, UC125 Reject (GBR-17). Everything is under /admin/**,
 * so only the ADMIN role reaches it, photos included. Coded by Bắc (Week08 task 2.10), Tỉnh reviews.
 */
@Controller
@RequestMapping("/admin/id-verifications")
public class IdVerificationAdminController {

    private final IdVerificationService verificationService;
    private final CurrentUserService currentUserService;

    public IdVerificationAdminController(IdVerificationService verificationService, CurrentUserService currentUserService) {
        this.verificationService = verificationService;
        this.currentUserService = currentUserService;
    }

    @GetMapping
    public String list(Model model) {
        model.addAttribute("requests", verificationService.pending());
        return "admin/id-verifications";
    }

    @GetMapping("/{id}")
    public String detail(@PathVariable Long id, Model model) {
        model.addAttribute("request", verificationService.detail(id));
        return "admin/id-verification-detail";
    }

    /** The photos are never cached by the browser and never served as static files. */
    @GetMapping("/{id}/photos/{kind}")
    public ResponseEntity<Resource> photo(@PathVariable Long id, @PathVariable String kind) {
        IdPhoto p = verificationService.photo(id, IdPhotoKind.fromSlug(kind));
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(p.contentType()))
                .cacheControl(CacheControl.noStore())
                .body(p.resource());
    }

    @PostMapping("/{id}/approve")
    public String approve(@PathVariable Long id, Authentication auth, RedirectAttributes ra) {
        Long adminId = currentUserService.requireUserId(auth.getName());
        try {
            verificationService.approve(id, adminId);
            ra.addFlashAttribute("successMessage", "Đã duyệt yêu cầu xác minh. Ảnh đã được xóa.");
        } catch (VerificationRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
            return "redirect:/admin/id-verifications/" + id;
        }
        return "redirect:/admin/id-verifications";
    }

    @PostMapping("/{id}/reject")
    public String reject(@PathVariable Long id, @RequestParam(value = "reason", required = false) String reason,
                         Authentication auth, RedirectAttributes ra) {
        Long adminId = currentUserService.requireUserId(auth.getName());
        try {
            verificationService.reject(id, adminId, reason);
            ra.addFlashAttribute("successMessage", "Đã từ chối yêu cầu xác minh. Ảnh đã được xóa.");
        } catch (VerificationRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
            return "redirect:/admin/id-verifications/" + id;
        }
        return "redirect:/admin/id-verifications";
    }

    @ExceptionHandler(NoSuchElementException.class)
    public String notFound(RedirectAttributes ra) {
        ra.addFlashAttribute("errorMessage", "Không tìm thấy yêu cầu xác minh hoặc ảnh đã bị xóa.");
        return "redirect:/admin/id-verifications";
    }
}
