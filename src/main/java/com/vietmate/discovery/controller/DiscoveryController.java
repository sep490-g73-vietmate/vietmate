package com.vietmate.discovery.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * Pages of the discovery module (SCR-20, SCR-21, SCR-22, SCR-23, SCR-24). Owner: Tùng.
 * Each method only returns its view built from the mockups.
 */
@Controller
public class DiscoveryController {

    /** SCR-20 Trip Discovery & Filter – UC42, UC43, UC45. TODO: load the view data and add the POST handlers. */
    @GetMapping("/discover")
    public String discover() {
        return "discovery/discover";
    }

    /** SCR-21 Favorite Trips – UC47. TODO: load the view data and add the POST handlers. */
    @GetMapping("/favorites")
    public String favoriteTrips() {
        return "discovery/favorite-trips";
    }

    /** SCR-22 Compare Trips – UC46. TODO: load the view data and add the POST handlers. */
    @GetMapping("/discover/compare")
    public String compareTrips() {
        return "discovery/compare-trips";
    }

    /** SCR-23 Public Trip Details – UC44, UC45, UC48, UC50. TODO: load the view data and add the POST handlers. */
    @GetMapping("/discover/{tripId}")
    public String publicTripDetail(@PathVariable Long tripId) {
        return "discovery/public-trip-detail";
    }

    /** SCR-24 Review Join Requests – UC49. TODO: load the view data and add the POST handlers. */
    @GetMapping("/trips/{tripId}/join-requests")
    public String joinRequests(@PathVariable Long tripId) {
        return "discovery/join-requests";
    }
}
