package com.vietmate.account.controller;

import com.vietmate.account.dto.ProfileUpdateForm;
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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;
import java.util.List;

@Controller
@RequestMapping("/profile")
public class ProfileController {

    private final ProfileService profileService;
    private final UserRepository userRepository;

    public ProfileController(ProfileService profileService, UserRepository userRepository) {
        this.profileService = profileService;
        this.userRepository = userRepository;
    }

    @GetMapping
    public String showProfileForm(Authentication authentication, Model model) {
        String email = authentication.getName();
        ProfileUpdateForm form = profileService.getProfileFormByEmail(email);
        User user = userRepository.findByEmail(email).orElse(null);

        model.addAttribute("form", form);
        model.addAttribute("user", user);
        addReferenceAttributes(model);

        return "account/my-profile";
    }

    @PostMapping
    public String updateProfile(@Valid @ModelAttribute("form") ProfileUpdateForm form,
                                BindingResult bindingResult,
                                Authentication authentication,
                                Model model,
                                RedirectAttributes redirectAttributes) {
        String email = authentication.getName();
        User user = userRepository.findByEmail(email).orElse(null);

        if (bindingResult.hasErrors()) {
            form.setCurrentAvatarUrl(user != null ? user.getAvatarUrl() : null);
            model.addAttribute("user", user);
            addReferenceAttributes(model);
            return "account/my-profile";
        }

        try {
            profileService.updateProfile(email, form);
            redirectAttributes.addFlashAttribute("successMessage", "Cập nhật hồ sơ du lịch thành công!");
            return "redirect:/profile?saved=true";
        } catch (IllegalArgumentException e) {
            bindingResult.rejectValue("avatarFile", "error.avatar", e.getMessage());
            form.setCurrentAvatarUrl(user != null ? user.getAvatarUrl() : null);
            model.addAttribute("user", user);
            addReferenceAttributes(model);
            return "account/my-profile";
        } catch (IOException e) {
            model.addAttribute("errorMessage", "Không thể lưu tệp ảnh tải lên: " + e.getMessage());
            form.setCurrentAvatarUrl(user != null ? user.getAvatarUrl() : null);
            model.addAttribute("user", user);
            addReferenceAttributes(model);
            return "account/my-profile";
        }
    }

    private void addReferenceAttributes(Model model) {
        model.addAttribute("genders", Gender.values());
        model.addAttribute("travelStyles", TravelStyle.values());
        model.addAttribute("budgetLevels", BudgetLevel.values());
        model.addAttribute("allInterests", List.of(
                new InterestOption("BEACH", "Biển", "🏖️"),
                new InterestOption("MOUNTAIN", "Núi", "⛰️"),
                new InterestOption("FOOD", "Ẩm thực", "🍜"),
                new InterestOption("CULTURE", "Văn hóa", "🏛️"),
                new InterestOption("ADVENTURE", "Phiêu lưu", "🧗‍♂️"),
                new InterestOption("PHOTOGRAPHY", "Nhiếp ảnh", "📸"),
                new InterestOption("CAMPING", "Cắm trại", "⛺"),
                new InterestOption("RESORT", "Nghỉ dưỡng", "🍹")
        ));
    }

    public record InterestOption(String code, String name, String icon) {}
}
