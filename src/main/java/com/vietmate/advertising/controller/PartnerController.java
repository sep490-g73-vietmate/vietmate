package com.vietmate.advertising.controller;

import com.vietmate.member.service.CurrentUserService;
import com.vietmate.advertising.dto.PartnerForm;
import com.vietmate.advertising.entity.AdEnums;
import com.vietmate.advertising.entity.Partner;
import com.vietmate.advertising.service.AdRuleException;
import com.vietmate.advertising.service.PartnerProfileService;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.Optional;

/**
 * SCR-47 Partner Profile – UC133 Register as Partner, UC134 Update Partner Profile – and UC135 View Advertising Prices
 * (W11-4.1, Tỉnh). The banners of the partner are {@link PartnerBannerController} (Bắc).
 */
@Controller
public class PartnerController {

    private final PartnerProfileService service;
    private final CurrentUserService currentUser;

    public PartnerController(PartnerProfileService service, CurrentUserService currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    /** SCR-47: the register form (UC133) or the profile with its edit form (UC134). */
    @GetMapping("/partner")
    public String profile(Authentication auth, Model model) {
        Optional<Partner> partner = service.profile(userId(auth));
        if (!model.containsAttribute("form")) {
            model.addAttribute("form", partner.map(PartnerForm::of).orElseGet(PartnerForm::new));
        }
        return page(partner.orElse(null), model);
    }

    /** UC133 Register as Partner. */
    @PostMapping("/partner")
    public String register(@Valid @ModelAttribute("form") PartnerForm form, BindingResult result,
                           Authentication auth, Model model, RedirectAttributes ra) {
        Long userId = userId(auth);
        if (result.hasErrors()) {
            return page(service.profile(userId).orElse(null), model);
        }
        try {
            service.register(userId, form);
        } catch (AdRuleException e) {
            model.addAttribute("errorMessage", e.getMessage());
            return page(service.profile(userId).orElse(null), model);
        }
        ra.addFlashAttribute("successMessage", "Bạn đã là đối tác của VietMate. Hãy xem bảng giá và gửi banner đầu tiên.");
        return "redirect:/partner";
    }

    /** UC134 Update Partner Profile. */
    @PostMapping("/partner/profile")
    public String update(@Valid @ModelAttribute("form") PartnerForm form, BindingResult result,
                         Authentication auth, Model model, RedirectAttributes ra) {
        Long userId = userId(auth);
        if (result.hasErrors()) {
            return page(service.profile(userId).orElse(null), model);
        }
        try {
            service.update(userId, form);
        } catch (AdRuleException e) {
            model.addAttribute("errorMessage", e.getMessage());
            return page(service.profile(userId).orElse(null), model);
        }
        ra.addFlashAttribute("successMessage", "Đã lưu hồ sơ đối tác.");   // MSG05
        return "redirect:/partner";
    }

    /** UC135 View Advertising Prices (Partner only). */
    @GetMapping("/partner/prices")
    public String prices(Authentication auth, Model model, RedirectAttributes ra) {
        try {
            model.addAttribute("prices", service.prices(userId(auth)));
        } catch (AdRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
            return "redirect:/partner";
        }
        return "advertising/partner-prices";
    }

    private String page(Partner partner, Model model) {
        model.addAttribute("partner", partner);
        model.addAttribute("businessTypes", AdEnums.BusinessType.values());
        return "advertising/partner-profile";
    }

    private Long userId(Authentication auth) {
        return currentUser.requireUserId(auth.getName());
    }
}
