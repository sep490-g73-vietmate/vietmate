package com.vietmate.advertising.controller;

import com.vietmate.advertising.dto.AdPriceForm;
import com.vietmate.advertising.service.AdRuleException;
import com.vietmate.advertising.service.AdvertisingAdminService;
import com.vietmate.member.service.CurrentUserService;
import jakarta.validation.Valid;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.function.Consumer;

/** Admin side of advertising: SCR-51 prices, SCR-52 banners, SCR-53 payments, SCR-54 running banners and report. Owner: Bắc. */
@Controller
@RequestMapping("/admin")
public class AdvertisingAdminController {

    private final AdvertisingAdminService service;
    private final CurrentUserService currentUser;

    public AdvertisingAdminController(AdvertisingAdminService service, CurrentUserService currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    @GetMapping("/advertising")
    public String home() {
        return "redirect:/admin/advertising/banners";
    }

    @GetMapping("/advertising/prices")
    public String prices(Model model) {
        if (!model.containsAttribute("form")) {
            AdPriceForm form = new AdPriceForm();
            form.setEffectiveFrom(LocalDate.now());
            model.addAttribute("form", form);
        }
        return pricesPage(model);
    }

    @PostMapping("/advertising/prices")
    public String addPrice(@Valid @ModelAttribute("form") AdPriceForm form, BindingResult result, Authentication auth,
                           Model model, RedirectAttributes ra) {
        if (result.hasErrors()) {
            return pricesPage(model);
        }
        try {
            service.addPrice(adminId(auth), form);
        } catch (AdRuleException e) {
            model.addAttribute("errorMessage", e.getMessage());
            return pricesPage(model);
        }
        ra.addFlashAttribute("successMessage", "Đã thêm bảng giá mới.");
        return "redirect:/admin/advertising/prices";
    }

    private String pricesPage(Model model) {
        model.addAttribute("current", service.currentPrices());
        model.addAttribute("history", service.prices());
        return page(model, "prices", "advertising/prices");
    }

    @GetMapping("/advertising/banners")
    public String banners(Model model) {
        model.addAttribute("banners", service.bannersToReview());
        model.addAttribute("current", service.currentPrices());
        return page(model, "banners", "advertising/banner-review");
    }

    @PostMapping("/advertising/banners/{id}/approve")
    public String approveBanner(@PathVariable Long id, Authentication auth, RedirectAttributes ra) {
        return act(ra, "banners", "Đã duyệt banner.", admin -> service.approveBanner(admin, id), auth);
    }

    @PostMapping("/advertising/banners/{id}/reject")
    public String rejectBanner(@PathVariable Long id, @RequestParam(required = false) String reason, Authentication auth, RedirectAttributes ra) {
        return act(ra, "banners", "Đã từ chối banner.", admin -> service.rejectBanner(admin, id, reason), auth);
    }

    @GetMapping("/advertising/banners/{id}/image")
    public ResponseEntity<Resource> bannerImage(@PathVariable Long id, @RequestParam(defaultValue = "false") boolean pending) {
        return file(service.bannerImage(id, pending));
    }

    @GetMapping("/advertising/payments")
    public String payments(Model model) {
        model.addAttribute("payments", service.paymentsToReview());
        return page(model, "payments", "advertising/payment-review");
    }

    @PostMapping("/advertising/payments/{id}/approve")
    public String approvePayment(@PathVariable Long id, Authentication auth, RedirectAttributes ra) {
        return act(ra, "payments", "Đã duyệt thanh toán, bảng kê chuyển sang đã trả.", admin -> service.approvePayment(admin, id), auth);
    }

    @PostMapping("/advertising/payments/{id}/reject")
    public String rejectPayment(@PathVariable Long id, @RequestParam(required = false) String reason, Authentication auth, RedirectAttributes ra) {
        return act(ra, "payments", "Đã từ chối thanh toán.", admin -> service.rejectPayment(admin, id, reason), auth);
    }

    @GetMapping("/advertising/payments/{id}/receipt")
    public ResponseEntity<Resource> receipt(@PathVariable Long id) {
        return file(service.paymentReceipt(id));
    }

    @GetMapping("/advertising/running")
    public String running(Model model) {
        model.addAttribute("banners", service.runningBanners());
        return page(model, "running", "advertising/running");
    }

    @PostMapping("/advertising/running/{id}/pause")
    public String pause(@PathVariable Long id, Authentication auth, RedirectAttributes ra) {
        return act(ra, "running", "Đã tạm dừng banner.", admin -> service.pauseBanner(admin, id), auth);
    }

    @PostMapping("/advertising/running/{id}/resume")
    public String resume(@PathVariable Long id, Authentication auth, RedirectAttributes ra) {
        return act(ra, "running", "Banner đã chạy lại.", admin -> service.resumeBanner(admin, id), auth);
    }

    @GetMapping("/revenue")
    public String revenue(@RequestParam(defaultValue = "6") int months, Model model) {
        model.addAttribute("report", service.revenue(months));
        model.addAttribute("active", "revenue");
        return "advertising/revenue";
    }

    @GetMapping("/revenue/export.csv")
    public ResponseEntity<byte[]> revenueCsv(@RequestParam(defaultValue = "6") int months) {
        // The byte order mark makes Excel read the Vietnamese headers as UTF-8
        byte[] body = ("﻿" + service.revenueCsv(months)).getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"doanh-thu-quang-cao.csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(body);
    }

    private String page(Model model, String section, String view) {
        model.addAttribute("active", "advertising");
        model.addAttribute("section", section);
        return view;
    }

    private String act(RedirectAttributes ra, String section, String success, Consumer<Long> action, Authentication auth) {
        try {
            action.accept(adminId(auth));
            ra.addFlashAttribute("successMessage", success);
        } catch (AdRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/admin/advertising/" + section;
    }

    private Long adminId(Authentication auth) {
        return currentUser.requireUserId(auth.getName());
    }

    private static ResponseEntity<Resource> file(Resource resource) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(MediaTypeFactory.getMediaType(resource).orElse(MediaType.APPLICATION_OCTET_STREAM))
                .body(resource);
    }
}
