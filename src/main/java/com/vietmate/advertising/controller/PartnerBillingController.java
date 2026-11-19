package com.vietmate.advertising.controller;

import com.vietmate.advertising.dto.PaymentForm;
import com.vietmate.advertising.service.AdRuleException;
import com.vietmate.advertising.service.PartnerBillingService;
import com.vietmate.common.exception.BusinessException;
import com.vietmate.member.service.CurrentUserService;
import jakarta.validation.Valid;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** SCR-50 Statements & Payments: UC141, UC142, UC143 (W11-4.4, Tỉnh). */
@Controller
public class PartnerBillingController {

    private final PartnerBillingService service;
    private final CurrentUserService currentUser;

    public PartnerBillingController(PartnerBillingService service, CurrentUserService currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    /** UC141 statements and UC143 payment history on one page; a non-partner is sent to SCR-47. */
    @GetMapping("/partner/statements")
    public String statements(Authentication auth, Model model, RedirectAttributes ra) {
        Long userId = userId(auth);
        try {
            model.addAttribute("statements", service.statements(userId));
            model.addAttribute("payments", service.payments(userId));
        } catch (AdRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
            return "redirect:/partner";
        }
        return "advertising/statements";
    }

    /** UC142 Submit Payment for one statement. */
    @PostMapping("/partner/statements/{id}/payments")
    public String submitPayment(@PathVariable Long id, @Valid @ModelAttribute("form") PaymentForm form, BindingResult result,
                                @RequestParam(value = "receipt", required = false) MultipartFile receipt,
                                Authentication auth, RedirectAttributes ra) {
        if (result.hasErrors()) {
            ra.addFlashAttribute("errorMessage", result.getFieldErrors().get(0).getDefaultMessage());
            ra.addFlashAttribute("openStatementId", id);
            return "redirect:/partner/statements#st-" + id;
        }
        try {
            service.submitPayment(userId(auth), id, form, receipt);
        } catch (BusinessException | AdRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
            ra.addFlashAttribute("openStatementId", id);
            return "redirect:/partner/statements#st-" + id;
        }
        ra.addFlashAttribute("successMessage", "Đã báo chuyển khoản. Admin sẽ đối chiếu với sao kê ngân hàng và xác nhận.");
        return "redirect:/partner/statements#payments";
    }

    /** The partner's own receipt (UC143). */
    @GetMapping("/partner/payments/{id}/receipt")
    public ResponseEntity<Resource> receipt(@PathVariable Long id, Authentication auth) {
        Resource resource = service.receipt(userId(auth), id);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(MediaTypeFactory.getMediaType(resource).orElse(MediaType.APPLICATION_OCTET_STREAM))
                .body(resource);
    }

    private Long userId(Authentication auth) {
        return currentUser.requireUserId(auth.getName());
    }
}
