package com.vietmate.account.controller;

import com.vietmate.account.dto.PublicProfileDto;
import com.vietmate.account.service.ProfilePrivacyService;
import com.vietmate.account.service.ProfileService;
import com.vietmate.member.service.CurrentUserService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.server.ResponseStatusException;

import java.util.NoSuchElementException;

@Controller
public class PublicProfileController {

    private final ProfileService profileService;
    private final ProfilePrivacyService privacyService;
    private final CurrentUserService currentUserService;

    public PublicProfileController(ProfileService profileService, ProfilePrivacyService privacyService,
                                   CurrentUserService currentUserService) {
        this.profileService = profileService;
        this.privacyService = privacyService;
        this.currentUserService = currentUserService;
    }

    @GetMapping("/users/{id}")
    public String showPublicProfile(@PathVariable("id") Long id,
                                    Authentication authentication,
                                    Model model) {
        String currentAuthEmail = authentication != null ? authentication.getName() : null;
        // UC019 (task 2.5): privacy settings decide what the viewer sees; a deactivated account answers 404.
        Long viewerId = currentAuthEmail == null ? null : currentUserService.requireUserId(currentAuthEmail);
        boolean admin = authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        model.addAttribute("privacy", privacyService.view(id, viewerId, admin));
        try {
            PublicProfileDto profile = profileService.getPublicProfile(id, currentAuthEmail);
            model.addAttribute("profile", profile);
            return "account/public-profile";
        } catch (NoSuchElementException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy người dùng");
        }
    }

    @GetMapping("/profile/{id}")
    public String redirectProfileAlias(@PathVariable("id") Long id) {
        return "redirect:/users/" + id;
    }
}
