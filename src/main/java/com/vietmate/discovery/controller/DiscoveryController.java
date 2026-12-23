package com.vietmate.discovery.controller;

import com.vietmate.common.exception.NotFoundException;
import com.vietmate.discovery.dto.DiscoveryViews;
import com.vietmate.discovery.service.DiscoveryMessages;
import com.vietmate.discovery.service.DiscoveryRuleException;
import com.vietmate.discovery.service.JoinRequestService;
import com.vietmate.discovery.service.PublicTripService;
import com.vietmate.itinerary.entity.TripTravelStyle;
import com.vietmate.member.service.CurrentUserService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * FE-05 Discover Public Trips: SCR-20 list and filters, SCR-23 details and join request, SCR-21 favourites,
 * SCR-22 comparison. Owner: Tỉnh. The list and the details are open to guests (UC006 – UC009).
 */
@Controller
public class DiscoveryController {

    private final PublicTripService tripService;
    private final JoinRequestService joinRequestService;
    private final CurrentUserService currentUserService;

    public DiscoveryController(PublicTripService tripService, JoinRequestService joinRequestService,
                               CurrentUserService currentUserService) {
        this.tripService = tripService;
        this.joinRequestService = joinRequestService;
        this.currentUserService = currentUserService;
    }

    /** The header links to /trips/explore. */
    @GetMapping("/trips/explore")
    public String explore() {
        return "redirect:/discover";
    }

    @GetMapping("/discover")
    public String discover(@RequestParam(required = false) String q,
                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                           @RequestParam(required = false) TripTravelStyle style,
                           @RequestParam(required = false) BigDecimal minBudget,
                           @RequestParam(required = false) BigDecimal maxBudget,
                           @RequestParam(required = false) Double minRating,
                           @RequestParam(required = false, defaultValue = "soon") String sort,
                           @RequestParam(defaultValue = "0") int page,
                           Authentication auth, Model model) {
        Long userId = viewerId(auth);
        DiscoveryViews.Filter filter = new DiscoveryViews.Filter(q, from, to, style, minBudget, maxBudget, minRating, sort);
        model.addAttribute("filter", filter);
        model.addAttribute("styles", TripTravelStyle.values());
        try {
            model.addAttribute("trips", tripService.search(filter, page, userId));
        } catch (DiscoveryRuleException e) {
            model.addAttribute("errorMessage", e.getMessage());
        }
        return "discovery/trip-list";
    }

    @GetMapping("/discover/{tripId}")
    public String publicTripDetail(@PathVariable Long tripId, Authentication auth, Model model) {
        Long userId = viewerId(auth);
        model.addAttribute("t", tripService.detail(tripId, userId));
        return "discovery/trip-detail";
    }

    @GetMapping("/discover/compare")
    public String compareTrips(@RequestParam(required = false) List<Long> ids, Authentication auth, Model model,
                               RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        try {
            model.addAttribute("trips", tripService.compare(ids, userId));
        } catch (DiscoveryRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
            return "redirect:/favorites";
        }
        return "discovery/compare";
    }

    @GetMapping("/favorites")
    public String favoriteTrips(Authentication auth, Model model) {
        model.addAttribute("trips", tripService.favorites(currentUserService.requireUserId(auth.getName())));
        model.addAttribute("maxCompare", PublicTripService.MAX_COMPARE);
        return "discovery/favorites";
    }

    @PostMapping("/discover/{tripId}/favorite")
    public String toggleFavorite(@PathVariable Long tripId, @RequestParam(required = false) String back,
                                 Authentication auth, RedirectAttributes ra) {
        try {
            boolean now = tripService.toggleFavorite(tripId, currentUserService.requireUserId(auth.getName()));
            ra.addFlashAttribute("successMessage", now ? DiscoveryMessages.MSG93_FAVOURITE_ADDED : DiscoveryMessages.MSG94_FAVOURITE_REMOVED);
        } catch (DiscoveryRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());   // MSG87: the trip is no longer public
        }
        return "redirect:" + safeBack(back, "/discover/" + tripId);
    }

    @PostMapping("/discover/{tripId}/join")
    public String join(@PathVariable Long tripId, @RequestParam(required = false) String message,
                       Authentication auth, RedirectAttributes ra) {
        try {
            joinRequestService.send(tripId, currentUserService.requireUserId(auth.getName()), message);
            ra.addFlashAttribute("successMessage", DiscoveryMessages.MSG86_SENT);
            return "redirect:/discover/" + tripId + "#join";
        } catch (DiscoveryRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
            // DEF-48: a trip that is no longer public, has started or is full has no detail page (404),
            // so the refusal is shown on the trip list instead of being lost
            if (!publicTripVisible(tripId, auth)) {
                return "redirect:/discover";
            }
            return "redirect:/discover/" + tripId;
        }
    }

    private boolean publicTripVisible(Long tripId, Authentication auth) {
        try {
            tripService.detail(tripId, viewerId(auth));
            return true;
        } catch (NotFoundException e) {
            return false;
        }
    }

    /** The signed-in user, or null for a guest (UC006 – UC009: guests see public trips without match score). */
    private Long viewerId(Authentication auth) {
        return auth == null || auth instanceof AnonymousAuthenticationToken ? null : currentUserService.requireUserId(auth.getName());
    }

    /** Only paths of this site are accepted, so the parameter cannot send the user to another website. */
    static String safeBack(String back, String fallback) {
        if (back == null || !back.startsWith("/") || back.startsWith("//") || back.contains("\\") || back.contains("://")) {
            return fallback;
        }
        return back;
    }
}
