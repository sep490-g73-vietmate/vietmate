package com.vietmate.account.controller;

import com.vietmate.account.dto.PublicProfileDto;
import com.vietmate.account.dto.ProfilePrivacyView;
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
                                    Model model,
                                    jakarta.servlet.http.HttpServletResponse response) {
        String currentAuthEmail = authentication != null ? authentication.getName() : null;
        // UC019: privacy settings decide what the viewer sees (UC014).
        Long viewerId = currentAuthEmail == null ? null : currentUserService.requireUserId(currentAuthEmail);
        boolean admin = authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        ProfilePrivacyView privacy = privacyService.view(id, viewerId, admin);
        if (!privacy.available()) {
            // W9 3.7: LOCKED, DEACTIVATED or unknown account. MSG27 only: the profile is not even loaded, so neither the
            // name nor the avatar can reach the page, and the three cases are the same 404 page (DR-54).
            response.setStatus(HttpStatus.NOT_FOUND.value());
            model.addAttribute("message", privacy.message());
            return "account/profile-unavailable";
        }
        model.addAttribute("privacy", privacy);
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
