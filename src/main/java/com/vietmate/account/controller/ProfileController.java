package com.vietmate.account.controller;

import com.vietmate.account.dto.ProfileUpdateForm;
import com.vietmate.account.dto.ProfileViewDto;
import com.vietmate.account.entity.BudgetLevel;
import com.vietmate.account.entity.Gender;
import com.vietmate.account.entity.TravelStyle;
import com.vietmate.account.entity.User;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.account.service.ProfileService;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;
import java.time.LocalDate;
import java.time.Period;
import java.util.List;

@Controller
public class ProfileController {

    private final ProfileService profileService;
    private final UserRepository userRepository;

    public ProfileController(ProfileService profileService, UserRepository userRepository) {
        this.profileService = profileService;
        this.userRepository = userRepository;
    }

    @GetMapping("/profile")
    public String redirectProfile() {
        return "redirect:/account/profile";
    }

    /**
     * Màn xem hồ sơ của tôi (chỉ đọc) – UC010 (Figma Frame 67:6072)
     */
    @GetMapping("/account/profile")
    public String viewProfile(Authentication authentication, Model model) {
        String email = authentication.getName();
        ProfileViewDto profile = profileService.getProfileView(email);
        User user = userRepository.findByEmail(email).orElse(null);

        model.addAttribute("profile", profile);
        model.addAttribute("user", user);

        return "account/my-profile";
    }

    /**
     * Màn chỉnh sửa hồ sơ – UC011, UC012 (Figma Frame 62:1596)
     */
    @GetMapping("/account/profile/edit")
    public String editProfileForm(Authentication authentication, Model model) {
        String email = authentication.getName();
        ProfileUpdateForm form = profileService.getProfileFormByEmail(email);
        User user = userRepository.findByEmail(email).orElse(null);

        model.addAttribute("form", form);
        model.addAttribute("user", user);
        addReferenceAttributes(model);

        return "account/profile-edit";
    }

    /**
     * Xử lý lưu hồ sơ chỉnh sửa
     */
    @PostMapping("/account/profile/edit")
    public String updateProfile(@Valid @ModelAttribute("form") ProfileUpdateForm form,
                                BindingResult bindingResult,
                                Authentication authentication,
                                Model model,
                                RedirectAttributes redirectAttributes) {
        String email = authentication.getName();
        User user = userRepository.findByEmail(email).orElse(null);

        // Validate ngày sinh phía controller (nếu có nhập)
        if (form.getDateOfBirth() != null) {
            LocalDate dob = form.getDateOfBirth();
            LocalDate today = LocalDate.now();
            if (dob.isAfter(today)) {
                bindingResult.rejectValue("dateOfBirth", "error.dateOfBirth", "Ngày sinh không được ở tương lai.");
            } else {
                int age = Period.between(dob, today).getYears();
                if (age > 120) {
                    bindingResult.rejectValue("dateOfBirth", "error.dateOfBirth", "Độ tuổi tính từ ngày sinh không được vượt quá 120.");
                }
            }
        }

        if (bindingResult.hasErrors()) {
            form.setCurrentAvatarUrl(user != null ? user.getAvatarUrl() : null);
            if (user != null) {
                form.setUsername(user.getUsername());
                form.setEmail(user.getEmail());
                form.setEmailVerified(user.isEmailVerified());
                form.setVerified(user.isVerified());
            }
            model.addAttribute("user", user);
            addReferenceAttributes(model);
            return "account/profile-edit";
        }

        try {
            profileService.updateProfile(email, form);
            redirectAttributes.addFlashAttribute("successMessage", "Đã lưu hồ sơ");
            return "redirect:/account/profile";
        } catch (IllegalArgumentException e) {
            model.addAttribute("errorMessage", e.getMessage());
            form.setCurrentAvatarUrl(user != null ? user.getAvatarUrl() : null);
            if (user != null) {
                form.setUsername(user.getUsername());
                form.setEmail(user.getEmail());
                form.setEmailVerified(user.isEmailVerified());
                form.setVerified(user.isVerified());
            }
            model.addAttribute("user", user);
            addReferenceAttributes(model);
            return "account/profile-edit";
        } catch (IOException e) {
            model.addAttribute("errorMessage", "Không lưu được ảnh vừa tải lên. Vui lòng thử lại với ảnh khác.");
            form.setCurrentAvatarUrl(user != null ? user.getAvatarUrl() : null);
            if (user != null) {
                form.setUsername(user.getUsername());
                form.setEmail(user.getEmail());
                form.setEmailVerified(user.isEmailVerified());
                form.setVerified(user.isVerified());
            }
            model.addAttribute("user", user);
            addReferenceAttributes(model);
            return "account/profile-edit";
        }
    }

    private void addReferenceAttributes(Model model) {
        model.addAttribute("genders", Gender.values());
        model.addAttribute("travelStyles", TravelStyle.values());
        model.addAttribute("budgetLevels", BudgetLevel.values());
        model.addAttribute("allInterests", List.of(
                new InterestOption("Biển", "Biển đảo", "🏖️"),
                new InterestOption("Núi", "Leo núi", "⛰️"),
                new InterestOption("Ẩm thực", "Ẩm thực", "🍜"),
                new InterestOption("Văn hóa", "Văn hóa & Lịch sử", "🏛️"),
                new InterestOption("Phiêu lưu", "Khám phá & Phiêu lưu", "🧗‍♂️"),
                new InterestOption("Chụp ảnh", "Nhiếp ảnh & Check-in", "📸"),
                new InterestOption("Cắm trại", "Cắm trại", "⛺"),
                new InterestOption("Cà phê", "Cà phê & Thư giãn", "☕"),
                new InterestOption("Mua sắm", "Mua sắm & Chợ đêm", "🛍️"),
                new InterestOption("Nghỉ dưỡng", "Nghỉ dưỡng cao cấp", "🍹")
        ));
    }

    public record InterestOption(String code, String name, String icon) {}
}
