package com.vietmate.community.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * Pages of the community module (SCR-25, SCR-26). Owner: Long.
 * Each method only returns its view built from the mockups.
 */
@Controller
public class CommunityController {

    /**
     * SCR-25 Travel Group Space – UC51, UC52. TODO: load the view data and add the
     * POST handlers.
     */
    @GetMapping("/trips/{tripId}/group")
    public String feed(@PathVariable Long tripId) {
        return "community/feed";
    }

    /** SCR-26 Group Chat – UC53 / UC068. Redirects to main chat controller. */
    @GetMapping("/trips/{tripId}/group/chat")
    public String chat(@PathVariable Long tripId) {
        return "redirect:/trips/" + tripId + "/chat";
    }
}
