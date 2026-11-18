package com.vietmate.advertising.controller;

import com.vietmate.advertising.dto.BannerForm;
import com.vietmate.advertising.entity.AdBanner;
import com.vietmate.advertising.service.AdRuleException;
import com.vietmate.advertising.service.PartnerBannerService;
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

/** Partner side of the banners: SCR-55 banner request form (UC136, UC138), my banners (UC137), cancel (UC139). Owner: Bắc. */
@Controller
public class PartnerBannerController {

    private final PartnerBannerService service;
    private final CurrentUserService currentUser;

    public PartnerBannerController(PartnerBannerService service, CurrentUserService currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    /** UC137 My Banners. */
    @GetMapping("/banners")
    public String myBanners(Authentication auth, Model model) {
        Long userId = userId(auth);
        model.addAttribute("partner", service.partnerOf(userId).orElse(null));
        model.addAttribute("banners", service.myBanners(userId));
        return "advertising/my-banners";
    }

    /** UC136 Submit Banner Request: the form with the current prices (UC135). */
    @GetMapping("/banners/new")
    public String newBanner(Authentication auth, Model model) {
        if (!model.containsAttribute("form")) {
            model.addAttribute("form", new BannerForm());
        }
        return formPage(userId(auth), model, null);
    }

    @PostMapping("/banners")
    public String submit(@Valid @ModelAttribute("form") BannerForm form, BindingResult result,
                         @RequestParam(value = "image", required = false) MultipartFile image,
                         Authentication auth, Model model, RedirectAttributes ra) {
        Long userId = userId(auth);
        if (result.hasErrors()) {
            return formPage(userId, model, null);
        }
        try {
            service.submit(userId, form, image);
        } catch (AdRuleException e) {
            model.addAttribute("errorMessage", e.getMessage());
            return formPage(userId, model, null);
        }
        ra.addFlashAttribute("successMessage", "Đã gửi banner. Banner chạy khi Admin duyệt; kỳ 30 ngày đầu tiên bắt đầu từ lúc duyệt.");
        return "redirect:/banners";
    }

    /** UC138 Edit Banner. */
    @GetMapping("/banners/{id}/edit")
    public String edit(@PathVariable Long id, Authentication auth, Model model, RedirectAttributes ra) {
        Long userId = userId(auth);
        AdBanner banner = service.banner(userId, id);
        if (banner.getStatus().name().equals("CANCELLED") || banner.getStatus().name().equals("ENDED")) {
            ra.addFlashAttribute("errorMessage", "Banner đã hủy hoặc đã kết thúc nên không sửa được.");
            return "redirect:/banners";
        }
        if (!model.containsAttribute("form")) {
            model.addAttribute("form", service.editForm(userId, id));
        }
        return formPage(userId, model, banner);
    }

    @PostMapping("/banners/{id}")
    public String update(@PathVariable Long id, @Valid @ModelAttribute("form") BannerForm form, BindingResult result,
                         @RequestParam(value = "image", required = false) MultipartFile image,
                         Authentication auth, Model model, RedirectAttributes ra) {
        Long userId = userId(auth);
        AdBanner banner = service.banner(userId, id);
        if (result.hasErrors()) {
            return formPage(userId, model, banner);
        }
        boolean running = banner.getStatus().name().equals("RUNNING") || banner.getStatus().name().equals("PAUSED");
        try {
            service.edit(userId, id, form, image);
        } catch (AdRuleException e) {
            model.addAttribute("errorMessage", e.getMessage());
            return formPage(userId, model, banner);
        }
        ra.addFlashAttribute("successMessage", running
                ? "Đã lưu. Nội dung mới chờ Admin duyệt, banner vẫn chạy nội dung cũ đến lúc đó; trần CPC áp dụng ngay."
                : "Đã lưu banner và gửi lại cho Admin duyệt.");
        return "redirect:/banners";
    }

    /** UC139 Cancel Banner. */
    @PostMapping("/banners/{id}/cancel")
    public String cancel(@PathVariable Long id, Authentication auth, RedirectAttributes ra) {
        try {
            service.cancel(userId(auth), id);
            ra.addFlashAttribute("successMessage", "Đã hủy banner.");
        } catch (AdRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/banners";
    }

    @GetMapping("/banners/{id}/image")
    public ResponseEntity<Resource> image(@PathVariable Long id, @RequestParam(defaultValue = "false") boolean pending,
                                          Authentication auth) {
        Resource resource = service.image(userId(auth), id, pending);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(MediaTypeFactory.getMediaType(resource).orElse(MediaType.APPLICATION_OCTET_STREAM))
                .body(resource);
    }

    @org.springframework.web.bind.annotation.ExceptionHandler(AdRuleException.class)
    public String noPartner(AdRuleException e, RedirectAttributes ra) {
        ra.addFlashAttribute("errorMessage", e.getMessage());
        return "redirect:/banners";
    }

    private String formPage(Long userId, Model model, AdBanner banner) {
        model.addAttribute("partner", service.partnerOf(userId).orElse(null));
        model.addAttribute("prices", service.currentPrices());
        model.addAttribute("provinces", service.provinces());
        model.addAttribute("banner", banner);
        return "advertising/banner-form";
    }

    private Long userId(Authentication auth) {
        return currentUser.requireUserId(auth.getName());
    }
}
