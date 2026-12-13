package com.vietmate.advertising.controller;

import com.vietmate.advertising.dto.AdViews;
import com.vietmate.advertising.entity.AdEnums;
import com.vietmate.advertising.service.AdDisplayService;
import com.vietmate.member.service.CurrentUserService;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.List;

/**
 * Banners for a page, called from the templates as {@code ${@adSlots.home(2)}} or {@code ${@adSlots.trip(t.destination, 'TRIP')}}
 * (fragment advertising/fragments/slot). An advertising problem never breaks the page: it only shows no banner. Owner: Bắc.
 */
@Component("adSlots")
public class AdSlots {

    private static final Logger log = LoggerFactory.getLogger(AdSlots.class);

    private final AdDisplayService display;
    private final CurrentUserService users;

    public AdSlots(AdDisplayService display, CurrentUserService users) {
        this.display = display;
        this.users = users;
    }

    /** Home slots (two boxes on each side, taking turns): nationwide HOME campaigns. */
    public List<AdViews.ShownBanner> home(int count) {
        return pick(AdEnums.Placement.HOME, null, AdEnums.AdPage.HOME, count);
    }

    /** Trip and itinerary pages (two boxes on each side that take turns, up to six banners): PROVINCE campaigns of the destination's province / city and the nationwide ones. */
    public List<AdViews.ShownBanner> trip(String destination, String page) {
        try {
            String province = display.provinceOf(destination).orElse(null);
            return pick(AdEnums.Placement.PROVINCE, province, AdEnums.AdPage.valueOf(page), 6);
        } catch (RuntimeException e) {
            log.warn("No banner for {}: {}", destination, e.toString());
            return List.of();
        }
    }

    private List<AdViews.ShownBanner> pick(AdEnums.Placement placement, String province, AdEnums.AdPage page, int count) {
        try {
            if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs)) {
                return List.of();
            }
            HttpServletRequest request = attrs.getRequest();
            return display.pick(placement, province, page, count,
                    AdDisplayController.visitor(request, SecurityContextHolder.getContext().getAuthentication(), users));
        } catch (RuntimeException e) {
            log.warn("No banner on {}: {}", page, e.toString());
            return List.of();
        }
    }
}
