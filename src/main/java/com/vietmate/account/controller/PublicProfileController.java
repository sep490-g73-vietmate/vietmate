package com.vietmate.account.controller;

import com.vietmate.account.dto.PublicUserProfileDto;
import com.vietmate.account.entity.User;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.account.service.UserProfileService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@Controller
public class PublicProfileController {

    private final UserRepository userRepository;
    private final UserProfileService userProfileService;

    public PublicProfileController(UserRepository userRepository,
                                   UserProfileService userProfileService) {
        this.userRepository = userRepository;
        this.userProfileService = userProfileService;
    }

    /**
     * Xem hồ sơ người dùng khác – UC019 (Frame 62:2277, 62:2509, 62:2608)
     */
    @GetMapping("/users/{username}")
    public String showPublicProfile(@PathVariable("username") String username,
                                    Authentication authentication,
                                    Model model) {
        if (authentication == null || !authentication.isAuthenticated() || "anonymousUser".equals(authentication.getPrincipal())) {
            return "redirect:/sign-in";
        }

        String email = authentication.getName();
        User viewer = userRepository.findByEmail(email).orElse(null);
        if (viewer != null && viewer.getUsername() != null && viewer.getUsername().equalsIgnoreCase(username)) {
            return "redirect:/account/profile";
        }

        boolean isViewerAdmin = authentication.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));

        PublicUserProfileDto profile = userProfileService.getPublicProfile(username, email, isViewerAdmin);
        model.addAttribute("profile", profile);
        return "account/public-profile";
    }
}
