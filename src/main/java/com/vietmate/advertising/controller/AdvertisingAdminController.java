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

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.function.Consumer;

/**
 * Admin side of advertising (FE-09): SCR-51 prices (UC144), SCR-52 banners (UC145, UC146), SCR-53 top-ups (UC147, UC148),
 * SCR-54 campaigns and report (UC149, UC150), SCR-56 partners (UC151, UC152, documents UC155, UC156) and click disputes (UC154). Owner: Bắc.
 */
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

    // ------------------------------------------------------------------ UC144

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
        ra.addFlashAttribute("successMessage", "Đã thêm giá mới. Các lượt nhấp trước ngày hiệu lực vẫn tính theo giá cũ.");
        return "redirect:/admin/advertising/prices";
    }

    private String pricesPage(Model model) {
        model.addAttribute("current", service.currentPrices());
        model.addAttribute("history", service.prices());
        return page(model, "prices", "advertising/prices");
    }

    // ------------------------------------------------------------------ UC145 / UC146

    @GetMapping("/advertising/banners")
    public String banners(Model model) {
        model.addAttribute("banners", service.bannersToReview());
        return page(model, "banners", "advertising/banner-review");
    }

    @PostMapping("/advertising/banners/{id}/approve")
    public String approveBanner(@PathVariable Long id, Authentication auth, RedirectAttributes ra) {
        return act(ra, "/admin/advertising/banners", "Đã duyệt banner.", admin -> service.approveBanner(admin, id), auth);
    }

    @PostMapping("/advertising/banners/{id}/reject")
    public String rejectBanner(@PathVariable Long id, @RequestParam(required = false) String reason, Authentication auth,
                               RedirectAttributes ra) {
        return act(ra, "/admin/advertising/banners", "Đã từ chối banner.", admin -> service.rejectBanner(admin, id, reason), auth);
    }

    @GetMapping("/advertising/banners/{id}/image")
    public ResponseEntity<Resource> bannerImage(@PathVariable Long id, @RequestParam(defaultValue = "false") boolean pending) {
        return file(service.bannerImage(id, pending));
    }

    // ------------------------------------------------------------------ UC147 / UC148

    @GetMapping("/advertising/top-ups")
    public String topUps(Model model) {
        model.addAttribute("topUps", service.topUpsToReview());
        return page(model, "top-ups", "advertising/topup-review");
    }

    @PostMapping("/advertising/top-ups/{id}/approve")
    public String approveTopUp(@PathVariable Long id, @RequestParam(required = false) BigDecimal receivedAmount,
                               Authentication auth, RedirectAttributes ra) {
        return act(ra, "/admin/advertising/top-ups", "Đã duyệt nạp tiền, ví của đối tác đã được cộng.",
                admin -> service.approveTopUp(admin, id, receivedAmount), auth);
    }

    @PostMapping("/advertising/top-ups/{id}/reject")
    public String rejectTopUp(@PathVariable Long id, @RequestParam(required = false) String reason, Authentication auth,
                              RedirectAttributes ra) {
        return act(ra, "/admin/advertising/top-ups", "Đã từ chối nạp tiền.", admin -> service.rejectTopUp(admin, id, reason), auth);
    }

    @GetMapping("/advertising/top-ups/{id}/receipt")
    public ResponseEntity<Resource> receipt(@PathVariable Long id) {
        return file(service.receipt(id));
    }

    // ------------------------------------------------------------------ UC149

    @GetMapping("/advertising/campaigns")
    public String campaigns(Model model) {
        model.addAttribute("campaigns", service.campaigns());
        return page(model, "campaigns", "advertising/campaigns-admin");
    }

    @PostMapping("/advertising/campaigns/{id}/suspend")
    public String suspend(@PathVariable Long id, @RequestParam(required = false) String reason, Authentication auth,
                          RedirectAttributes ra) {
        return act(ra, "/admin/advertising/campaigns", "Đã tạm ngưng chiến dịch.", admin -> service.suspendCampaign(admin, id, reason), auth);
    }

    @PostMapping("/advertising/campaigns/{id}/reinstate")
    public String reinstate(@PathVariable Long id, Authentication auth, RedirectAttributes ra) {
        return act(ra, "/admin/advertising/campaigns", "Chiến dịch đã chạy lại.", admin -> service.reinstateCampaign(admin, id), auth);
    }

    // ------------------------------------------------------------------ UC151 / UC152, wallet adjustments

    @GetMapping("/advertising/partners")
    public String partners(Model model) {
        model.addAttribute("partners", service.partners());
        model.addAttribute("toReview", service.partnersToReview());
        return page(model, "partners", "advertising/partners");
    }

    @GetMapping("/advertising/partners/{id}")
    public String partner(@PathVariable Long id, Model model) {
        model.addAttribute("d", service.partner(id));
        return page(model, "partners", "advertising/partner-detail");
    }

    @PostMapping("/advertising/partners/{id}/approve")
    public String approvePartner(@PathVariable Long id, Authentication auth, RedirectAttributes ra) {
        return act(ra, "/admin/advertising/partners/" + id, "Đã duyệt hồ sơ đối tác.", admin -> service.approvePartner(admin, id), auth);
    }

    @PostMapping("/advertising/partners/{id}/reject")
    public String rejectPartner(@PathVariable Long id, @RequestParam(required = false) String reason, Authentication auth,
                                RedirectAttributes ra) {
        return act(ra, "/admin/advertising/partners/" + id, "Đã từ chối hồ sơ đối tác.", admin -> service.rejectPartner(admin, id, reason), auth);
    }

    @GetMapping("/advertising/partners/{id}/licence")
    public ResponseEntity<Resource> partnerLicence(@PathVariable Long id) {
        return file(service.partnerLicence(id));
    }

    @PostMapping("/advertising/partners/{id}/lock")
    public String lock(@PathVariable Long id, @RequestParam(required = false) String reason, Authentication auth, RedirectAttributes ra) {
        return act(ra, "/admin/advertising/partners/" + id, "Đã khóa đối tác; các chiến dịch đã tạm ngưng.",
                admin -> service.lockPartner(admin, id, reason), auth);
    }

    @PostMapping("/advertising/partners/{id}/unlock")
    public String unlock(@PathVariable Long id, Authentication auth, RedirectAttributes ra) {
        return act(ra, "/admin/advertising/partners/" + id, "Đã mở khóa đối tác.", admin -> service.unlockPartner(admin, id), auth);
    }

    @PostMapping("/advertising/partners/{id}/adjust")
    public String adjust(@PathVariable Long id, @RequestParam(required = false) BigDecimal amount,
                         @RequestParam(required = false) String reason, Authentication auth, RedirectAttributes ra) {
        return act(ra, "/admin/advertising/partners/" + id, "Đã điều chỉnh ví.", admin -> service.adjustWallet(admin, id, amount, reason), auth);
    }

    // ------------------------------------------------------------------ UC154

    @GetMapping("/advertising/disputes")
    public String disputes(Model model) {
        model.addAttribute("disputes", service.disputes());
        return page(model, "disputes", "advertising/disputes");
    }

    @PostMapping("/advertising/disputes/{id}/accept")
    public String accept(@PathVariable Long id, @RequestParam(required = false) BigDecimal refund,
                         @RequestParam(required = false) String note, Authentication auth, RedirectAttributes ra) {
        return act(ra, "/admin/advertising/disputes", "Đã chấp nhận khiếu nại và hoàn tiền vào ví.",
                admin -> service.acceptDispute(admin, id, refund, note), auth);
    }

    @PostMapping("/advertising/disputes/{id}/reject")
    public String rejectDispute(@PathVariable Long id, @RequestParam(required = false) String note, Authentication auth,
                                RedirectAttributes ra) {
        return act(ra, "/admin/advertising/disputes", "Đã từ chối khiếu nại.", admin -> service.rejectDispute(admin, id, note), auth);
    }

    // ------------------------------------------------------------------ UC150

    @GetMapping("/revenue")
    public String revenue(@RequestParam(defaultValue = "6") int months, Model model) {
        model.addAttribute("report", service.report(months));
        model.addAttribute("active", "revenue");
        return "advertising/revenue";
    }

    @GetMapping("/revenue/export.csv")
    public ResponseEntity<byte[]> revenueCsv(@RequestParam(defaultValue = "6") int months) {
        // The byte order mark makes Excel read the Vietnamese headers as UTF-8
        byte[] body = ("﻿" + service.reportCsv(months)).getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"doanh-thu-quang-cao.csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(body);
    }

    // ------------------------------------------------------------------ helpers

    private String page(Model model, String section, String view) {
        model.addAttribute("active", "advertising");
        model.addAttribute("section", section);
        return view;
    }

    private String act(RedirectAttributes ra, String back, String ok, Consumer<Long> action, Authentication auth) {
        try {
            action.accept(adminId(auth));
            ra.addFlashAttribute("successMessage", ok);
        } catch (AdRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:" + back;
    }

    static ResponseEntity<Resource> file(Resource resource) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(MediaTypeFactory.getMediaType(resource).orElse(MediaType.APPLICATION_OCTET_STREAM))
                .body(resource);
    }

    private Long adminId(Authentication auth) {
        return currentUser.requireUserId(auth.getName());
    }
}
