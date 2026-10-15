package com.vietmate.account.controller;

import com.vietmate.account.dto.PublicProfileDto;
import com.vietmate.account.service.ProfileService;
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

    public PublicProfileController(ProfileService profileService) {
        this.profileService = profileService;
    }

    @GetMapping("/users/{id}")
    public String showPublicProfile(@PathVariable("id") Long id,
                                    Authentication authentication,
                                    Model model) {
        String currentAuthEmail = authentication != null ? authentication.getName() : null;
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
