package com.vietmate.discovery.controller;

import com.vietmate.discovery.service.DiscoveryMessages;
import com.vietmate.discovery.service.DiscoveryRuleException;
import com.vietmate.discovery.service.JoinRequestService;
import com.vietmate.member.service.CurrentUserService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** FE-05 Join Requests: the sender's list and SCR-24 Review Join Requests for the Trip Owner. Owner: Tỉnh. */
@Controller
public class JoinRequestController {

    private final JoinRequestService joinRequestService;
    private final CurrentUserService currentUserService;

    public JoinRequestController(JoinRequestService joinRequestService, CurrentUserService currentUserService) {
        this.joinRequestService = joinRequestService;
        this.currentUserService = currentUserService;
    }

    @GetMapping("/join-requests")
    public String mine(Authentication auth, Model model) {
        model.addAttribute("requests", joinRequestService.mine(currentUserService.requireUserId(auth.getName())));
        return "discovery/my-requests";
    }

    @PostMapping("/join-requests/{requestId}/cancel")
    public String cancel(@PathVariable Long requestId, Authentication auth, RedirectAttributes ra) {
        try {
            joinRequestService.cancel(requestId, currentUserService.requireUserId(auth.getName()));
            ra.addFlashAttribute("successMessage", DiscoveryMessages.MSG89_CANCELLED);
        } catch (DiscoveryRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/join-requests";
    }

    @GetMapping("/trips/{tripId}/join-requests")
    public String joinRequests(@PathVariable Long tripId, Authentication auth, Model model) {
        model.addAttribute("r", joinRequestService.forTrip(tripId, currentUserService.requireUserId(auth.getName())));
        return "discovery/trip-requests";
    }

    @PostMapping("/trips/{tripId}/join-requests/{requestId}/accept")
    public String accept(@PathVariable Long tripId, @PathVariable Long requestId, Authentication auth, RedirectAttributes ra) {
        Long ownerId = currentUserService.requireUserId(auth.getName());
        try {
            ra.addFlashAttribute("successMessage", DiscoveryMessages.msg90Accepted(joinRequestService.accept(tripId, requestId, ownerId)));
        } catch (DiscoveryRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());   // MSG87, MSG91 or MSG92
        }
        return "redirect:/trips/" + tripId + "/join-requests";
    }

    @PostMapping("/trips/{tripId}/join-requests/{requestId}/reject")
    public String reject(@PathVariable Long tripId, @PathVariable Long requestId, Authentication auth, RedirectAttributes ra) {
        Long ownerId = currentUserService.requireUserId(auth.getName());
        return run(tripId, ra, DiscoveryMessages.MSG05_SAVED, () -> joinRequestService.reject(tripId, requestId, ownerId));
    }

    private static String run(Long tripId, RedirectAttributes ra, String success, Runnable action) {
        try {
            action.run();
            ra.addFlashAttribute("successMessage", success);
        } catch (DiscoveryRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/trips/" + tripId + "/join-requests";
    }
}
