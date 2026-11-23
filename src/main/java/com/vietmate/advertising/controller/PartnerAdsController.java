package com.vietmate.advertising.controller;

import com.vietmate.advertising.dto.BannerInput;
import com.vietmate.advertising.dto.CampaignForm;
import com.vietmate.advertising.dto.DisputeForm;
import com.vietmate.advertising.dto.PartnerForm;
import com.vietmate.advertising.dto.TransferForm;
import com.vietmate.advertising.entity.AdEnums;
import com.vietmate.advertising.entity.AdTopUp;
import com.vietmate.advertising.service.AdRuleException;
import com.vietmate.advertising.service.AdRules;
import com.vietmate.advertising.service.CampaignService;
import com.vietmate.advertising.service.PartnerService;
import com.vietmate.advertising.service.WalletService;
import com.vietmate.member.service.CurrentUserService;
import jakarta.validation.Valid;
import org.springframework.core.io.Resource;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Partner side of advertising (FE-09): SCR-47 partner profile (UC133, UC134), SCR-48 my campaigns (UC137, UC139), SCR-55 campaign
 * form (UC135, UC136, UC138), SCR-49 statistics and disputes (UC140, UC153), SCR-50 wallet (UC141 – UC143). Owner: Bắc.
 */
@Controller
public class PartnerAdsController {

    private final PartnerService partners;
    private final CampaignService campaigns;
    private final WalletService wallet;
    private final CurrentUserService currentUser;

    public PartnerAdsController(PartnerService partners, CampaignService campaigns, WalletService wallet, CurrentUserService currentUser) {
        this.partners = partners;
        this.campaigns = campaigns;
        this.wallet = wallet;
        this.currentUser = currentUser;
    }

    // ------------------------------------------------------------------ UC133 / UC134

    @GetMapping("/partner-profile")
    public String profile(Authentication auth, Model model) {
        Long userId = userId(auth);
        if (!model.containsAttribute("form")) {
            model.addAttribute("form", partners.form(userId));
        }
        return profilePage(userId, model);
    }

    @PostMapping("/partner-profile")
    public String saveProfile(@Valid @ModelAttribute("form") PartnerForm form, BindingResult result,
                              @RequestParam(value = "licence", required = false) MultipartFile licence, Authentication auth,
                              Model model, RedirectAttributes ra) {
        Long userId = userId(auth);
        if (result.hasErrors()) {
            return profilePage(userId, model);
        }
        boolean isNew = partners.partnerOf(userId).isEmpty();
        boolean resubmitted = false;
        try {
            if (isNew) {
                partners.register(userId, form, licence);
            } else {
                resubmitted = partners.update(userId, form, licence);
            }
        } catch (AdRuleException e) {
            model.addAttribute("errorMessage", e.getMessage());
            return profilePage(userId, model);
        }
        ra.addFlashAttribute("successMessage", isNew
                ? "Đã gửi hồ sơ đối tác. Quản trị viên sẽ kiểm tra mã số thuế và giấy phép kinh doanh; sau khi được duyệt bạn nạp tiền và tạo chiến dịch."
                : resubmitted ? "Đã lưu hồ sơ. Giấy tờ thay đổi nên hồ sơ được gửi lại cho quản trị viên duyệt; chiến dịch đang chạy vẫn tiếp tục."
                : "Đã lưu hồ sơ đối tác.");
        return "redirect:/partner-profile";
    }

    @GetMapping("/partner-profile/licence")
    public ResponseEntity<Resource> licence(Authentication auth) {
        return AdvertisingAdminController.file(partners.licence(userId(auth)));
    }

    private String profilePage(Long userId, Model model) {
        model.addAttribute("partner", partners.partnerOf(userId).orElse(null));
        model.addAttribute("canRegister", partners.canRegister(userId));
        model.addAttribute("types", AdEnums.BusinessType.values());
        model.addAttribute("msg113", AdRules.MSG113);
        model.addAttribute("msg116", AdRules.MSG116);
        return "advertising/partner-profile";
    }

    // ------------------------------------------------------------------ UC137, UC139

    @GetMapping("/banners")
    public String oldBanners() {
        return "redirect:/campaigns";
    }

    @GetMapping("/campaigns")
    public String myCampaigns(Authentication auth, Model model) {
        Long userId = userId(auth);
        var partner = partners.partnerOf(userId).orElse(null);
        if (partner == null) {
            return "redirect:/partner-profile";
        }
        model.addAttribute("partner", partner);
        model.addAttribute("rows", campaigns.myCampaigns(userId));
        model.addAttribute("prices", campaigns.currentPrices());
        return "advertising/campaigns";
    }

    @PostMapping("/campaigns/{id}/pause")
    public String pause(@PathVariable Long id, Authentication auth, RedirectAttributes ra) {
        return act(ra, "/campaigns", "Đã tạm dừng chiến dịch.", () -> campaigns.pause(userId(auth), id));
    }

    @PostMapping("/campaigns/{id}/resume")
    public String resume(@PathVariable Long id, Authentication auth, RedirectAttributes ra) {
        return act(ra, "/campaigns", "Chiến dịch đã chạy lại.", () -> campaigns.resume(userId(auth), id));
    }

    @PostMapping("/campaigns/{id}/cancel")
    public String cancel(@PathVariable Long id, Authentication auth, RedirectAttributes ra) {
        return act(ra, "/campaigns", "Đã hủy chiến dịch. Tiền còn lại vẫn ở trong ví để dùng cho chiến dịch khác.",
                () -> campaigns.cancel(userId(auth), id));
    }

    // ------------------------------------------------------------------ UC135, UC136, UC138

    @GetMapping("/campaigns/new")
    public String newCampaign(Authentication auth, Model model) {
        Long userId = userId(auth);
        var partner = partners.partnerOf(userId).orElse(null);
        if (partner == null) {
            return "redirect:/partner-profile";
        }
        if (!model.containsAttribute("form")) {
            CampaignForm form = new CampaignForm();
            form.setPlacement(AdEnums.Placement.PROVINCE);
            form.setStartDate(LocalDate.now());
            form.setDailyBudget(BigDecimal.valueOf(50_000));
            model.addAttribute("form", form);
        }
        return formPage(model, null);
    }

    @PostMapping("/campaigns")
    public String create(@Valid @ModelAttribute("form") CampaignForm form, BindingResult result,
                         @RequestParam(value = "images", required = false) List<MultipartFile> images,
                         Authentication auth, Model model, RedirectAttributes ra) {
        Long userId = userId(auth);
        if (result.hasErrors()) {
            return formPage(model, null);
        }
        List<BannerInput> inputs = new ArrayList<>();
        for (int i = 0; i < AdRules.MAX_BANNERS; i++) {
            inputs.add(new BannerInput(at(form.getBannerTitles(), i), at(form.getBannerUrls(), i),
                    images != null && i < images.size() ? images.get(i) : null));
        }
        Long id;
        try {
            id = campaigns.create(userId, form, inputs);
        } catch (AdRuleException e) {
            model.addAttribute("errorMessage", e.getMessage());
            return formPage(model, null);
        }
        ra.addFlashAttribute("successMessage", "Đã gửi chiến dịch. Banner được hiển thị sau khi Admin duyệt (thường trong 24 giờ).");
        return "redirect:/campaigns/" + id;
    }

    @GetMapping("/campaigns/{id}/edit")
    public String edit(@PathVariable Long id, Authentication auth, Model model) {
        Long userId = userId(auth);
        if (!model.containsAttribute("form")) {
            model.addAttribute("form", campaigns.editForm(userId, id));
        }
        model.addAttribute("detail", campaigns.detail(userId, id, 7));
        return formPage(model, id);
    }

    @PostMapping("/campaigns/{id}")
    public String update(@PathVariable Long id, @Valid @ModelAttribute("form") CampaignForm form, BindingResult result,
                         Authentication auth, Model model, RedirectAttributes ra) {
        Long userId = userId(auth);
        if (!result.hasErrors()) {
            try {
                campaigns.update(userId, id, form);
                ra.addFlashAttribute("successMessage", "Đã lưu. Ngân sách và ngày chạy áp dụng ngay.");
                return "redirect:/campaigns/" + id;
            } catch (AdRuleException e) {
                model.addAttribute("errorMessage", e.getMessage());
            }
        }
        model.addAttribute("detail", campaigns.detail(userId, id, 7));
        return formPage(model, id);
    }

    @PostMapping("/campaigns/{id}/banners")
    public String addBanner(@PathVariable Long id, @RequestParam(required = false) String title,
                            @RequestParam(required = false) String targetUrl,
                            @RequestParam(value = "image", required = false) MultipartFile image,
                            Authentication auth, RedirectAttributes ra) {
        return act(ra, "/campaigns/" + id + "/edit", "Đã thêm banner; banner chờ Admin duyệt.",
                () -> campaigns.addBanner(userId(auth), id, new BannerInput(title, targetUrl, image)));
    }

    @PostMapping("/campaigns/{id}/banners/{bannerId}")
    public String editBanner(@PathVariable Long id, @PathVariable Long bannerId, @RequestParam(required = false) String title,
                             @RequestParam(required = false) String targetUrl,
                             @RequestParam(value = "image", required = false) MultipartFile image,
                             Authentication auth, RedirectAttributes ra) {
        return act(ra, "/campaigns/" + id + "/edit",
                "Đã lưu banner. Banner đang chạy giữ nội dung cũ cho đến khi Admin duyệt bản sửa.",
                () -> campaigns.editBanner(userId(auth), id, bannerId, new BannerInput(title, targetUrl, image)));
    }

    @PostMapping("/campaigns/{id}/banners/{bannerId}/remove")
    public String removeBanner(@PathVariable Long id, @PathVariable Long bannerId, Authentication auth, RedirectAttributes ra) {
        return act(ra, "/campaigns/" + id + "/edit", "Đã gỡ banner.", () -> campaigns.removeBanner(userId(auth), id, bannerId));
    }

    @GetMapping("/campaigns/banners/{bannerId}/image")
    public ResponseEntity<Resource> bannerImage(@PathVariable Long bannerId, @RequestParam(defaultValue = "false") boolean pending,
                                                Authentication auth) {
        return AdvertisingAdminController.file(campaigns.bannerImage(userId(auth), bannerId, pending));
    }

    private String formPage(Model model, Long campaignId) {
        model.addAttribute("campaignId", campaignId);
        model.addAttribute("prices", campaigns.currentPrices());
        model.addAttribute("provinces", campaigns.provinces());
        model.addAttribute("minDaily", AdRules.MIN_DAILY_BUDGET);
        return "advertising/campaign-form";
    }

    // ------------------------------------------------------------------ UC140, UC153

    @GetMapping("/campaigns/{id}")
    public String detail(@PathVariable Long id, @RequestParam(defaultValue = "30") int days, Authentication auth, Model model) {
        model.addAttribute("d", campaigns.detail(userId(auth), id, days));
        if (!model.containsAttribute("disputeForm")) {
            DisputeForm f = new DisputeForm();
            f.setFromDate(LocalDate.now().minusDays(1));
            f.setToDate(LocalDate.now());
            model.addAttribute("disputeForm", f);
        }
        return "advertising/campaign-detail";
    }

    @GetMapping("/campaigns/{id}/statistics.csv")
    public ResponseEntity<byte[]> statisticsCsv(@PathVariable Long id, @RequestParam(defaultValue = "30") int days, Authentication auth) {
        return csv(campaigns.statisticsCsv(userId(auth), id, days), "thong-ke-chien-dich-" + id + ".csv");
    }

    @PostMapping("/campaigns/{id}/disputes")
    public String dispute(@PathVariable Long id, @Valid @ModelAttribute("disputeForm") DisputeForm form, BindingResult result,
                          Authentication auth, RedirectAttributes ra) {
        if (result.hasErrors()) {
            ra.addFlashAttribute("errorMessage", result.getAllErrors().get(0).getDefaultMessage());
            return "redirect:/campaigns/" + id;
        }
        return act(ra, "/campaigns/" + id, "Đã gửi khiếu nại. Admin sẽ xem nhật ký click và trả lời bạn.",
                () -> campaigns.dispute(userId(auth), id, form));
    }

    // ------------------------------------------------------------------ UC141 – UC143

    @GetMapping("/wallet")
    public String wallet(Authentication auth, Model model) {
        Long userId = userId(auth);
        if (partners.partnerOf(userId).isEmpty()) {
            return "redirect:/partner-profile";
        }
        model.addAttribute("w", wallet.wallet(userId));
        model.addAttribute("minTopUp", AdRules.MIN_TOP_UP);
        if (!model.containsAttribute("transferForm")) {
            model.addAttribute("transferForm", new TransferForm());
        }
        return "advertising/wallet";
    }

    @PostMapping("/wallet/top-ups")
    public String topUp(@RequestParam(required = false) BigDecimal amount, Authentication auth, RedirectAttributes ra) {
        try {
            AdTopUp t = wallet.createTopUp(userId(auth), amount);
            ra.addFlashAttribute("successMessage", "Đã tạo yêu cầu nạp tiền. Hãy chuyển khoản với nội dung \"" + t.getTransferCode()
                    + "\" rồi bấm \"Báo đã chuyển khoản\".");
        } catch (AdRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/wallet";
    }

    @PostMapping("/wallet/top-ups/{id}/transfer")
    public String reportTransfer(@PathVariable Long id, @Valid @ModelAttribute("transferForm") TransferForm form, BindingResult result,
                                 @RequestParam(value = "receipt", required = false) MultipartFile receipt,
                                 Authentication auth, RedirectAttributes ra) {
        if (result.hasErrors()) {
            ra.addFlashAttribute("errorMessage", result.getAllErrors().get(0).getDefaultMessage());
            return "redirect:/wallet";
        }
        return act(ra, "/wallet", "Đã báo chuyển khoản. Ví được cộng tiền khi Admin đối chiếu sao kê và duyệt.",
                () -> wallet.reportTransfer(userId(auth), id, form, receipt));
    }

    @PostMapping("/wallet/top-ups/{id}/cancel")
    public String cancelTopUp(@PathVariable Long id, Authentication auth, RedirectAttributes ra) {
        return act(ra, "/wallet", "Đã hủy yêu cầu nạp tiền.", () -> wallet.cancelTopUp(userId(auth), id));
    }

    @GetMapping("/wallet/top-ups/{id}/receipt")
    public ResponseEntity<Resource> receipt(@PathVariable Long id, Authentication auth) {
        return AdvertisingAdminController.file(wallet.receipt(userId(auth), id));
    }

    @GetMapping("/wallet/transactions.csv")
    public ResponseEntity<byte[]> transactionsCsv(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                  @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                                  Authentication auth) {
        return csv(wallet.transactionsCsv(userId(auth), from, to), "giao-dich-vi-quang-cao.csv");
    }

    // ------------------------------------------------------------------ helpers

    @ExceptionHandler(AdRuleException.class)
    public String rule(AdRuleException e, RedirectAttributes ra) {
        ra.addFlashAttribute("errorMessage", e.getMessage());
        return "redirect:/partner-profile";
    }

    private static String act(RedirectAttributes ra, String back, String ok, Runnable action) {
        try {
            action.run();
            ra.addFlashAttribute("successMessage", ok);
        } catch (AdRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:" + back;
    }

    private static ResponseEntity<byte[]> csv(String text, String name) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + name + "\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(("﻿" + text).getBytes(StandardCharsets.UTF_8));
    }

    private static String at(List<String> list, int i) {
        return list != null && i < list.size() ? list.get(i) : null;
    }

    private Long userId(Authentication auth) {
        return currentUser.requireUserId(auth.getName());
    }
}
