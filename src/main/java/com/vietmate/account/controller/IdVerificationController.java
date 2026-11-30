package com.vietmate.account.controller;

import com.vietmate.account.service.IdVerificationService;
import com.vietmate.account.service.VerificationRuleException;
import com.vietmate.member.service.CurrentUserService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** SCR-44 Submit ID Verification – UC017 (GBR-17). Coded by Bắc in the account module (Week08 task 2.4), Long reviews. */
@Controller
@RequestMapping("/id-verifications")
public class IdVerificationController {

    static final String MSG36 = "Yêu cầu xác minh đã được gửi. Admin sẽ xem xét.";

    private final IdVerificationService verificationService;
    private final CurrentUserService currentUserService;

    public IdVerificationController(IdVerificationService verificationService, CurrentUserService currentUserService) {
        this.verificationService = verificationService;
        this.currentUserService = currentUserService;
    }

    @GetMapping
    public String page(Authentication auth, Model model) {
        Long userId = currentUserService.requireUserId(auth.getName());
        model.addAttribute("status", verificationService.status(userId));
        return "account/id-verification";
    }

    @PostMapping
    public String submit(@RequestParam(value = "idCard", required = false) MultipartFile idCard,
                         @RequestParam(value = "idCardBack", required = false) MultipartFile idCardBack,
                         @RequestParam(value = "portrait", required = false) MultipartFile portrait,
                         Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        try {
            verificationService.submit(userId, idCard, idCardBack, portrait);
            ra.addFlashAttribute("successMessage", MSG36);
        } catch (VerificationRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/id-verifications";
    }
}
