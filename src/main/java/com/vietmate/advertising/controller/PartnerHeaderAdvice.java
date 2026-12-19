package com.vietmate.advertising.controller;

import com.vietmate.advertising.service.PartnerService;
import com.vietmate.member.service.CurrentUserService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * Tells the header whether the signed-in Traveler already has a partner profile (UC133): a partner sees
 * "Quảng cáo đối tác" (campaigns, wallet, profile), everyone else sees "Đăng ký làm đối tác quảng cáo".
 * Services are looked up lazily so that web slice tests without them still render the layout.
 */
@ControllerAdvice
public class PartnerHeaderAdvice {

    private final ObjectProvider<PartnerService> partners;
    private final ObjectProvider<CurrentUserService> currentUser;

    public PartnerHeaderAdvice(ObjectProvider<PartnerService> partners, ObjectProvider<CurrentUserService> currentUser) {
        this.partners = partners;
        this.currentUser = currentUser;
    }

    @ModelAttribute("isPartner")
    public Boolean isPartner(Authentication auth) {
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
            return null;
        }
        PartnerService service = partners.getIfAvailable();
        CurrentUserService users = currentUser.getIfAvailable();
        if (service == null || users == null) {
            return null;
        }
        try {
            return service.partnerOf(users.requireUserId(auth.getName())).isPresent();
        } catch (RuntimeException e) {
            return null;
        }
    }
}
