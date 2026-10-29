package com.vietmate.account.web;

import com.vietmate.account.entity.User;
import com.vietmate.account.repository.UserRepository;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/** Puts the signed-in user's full name into every page so the header (layout/main) shows it instead of the e-mail. */
@ControllerAdvice(annotations = org.springframework.stereotype.Controller.class)
public class CurrentUserNameAdvice {

    private final UserRepository userRepository;

    public CurrentUserNameAdvice(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @ModelAttribute("currentUserName")
    public String currentUserName() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
            return null;
        }
        try {
            return userRepository.findByEmail(auth.getName())
                    .map(User::getFullName)
                    .filter(name -> !name.isBlank())
                    .orElse(null);
        } catch (RuntimeException e) {
            return null;   // never break a page because of the header
        }
    }
}
