package com.vietmate.itinerary.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * Old addresses of the itinerary module (SCR-11, SCR-12, SCR-16). Owner: Bắc.
 * The real pages are served by ItineraryController and TripRouteController; these addresses only redirect so that
 * the old mockups (invented data) are never shown. The mockup template files are kept.
 */
@Controller
public class TripController {

    /** SCR-11 Itinerary Creation (UC027, UC041) lives at /itineraries/new. */
    @GetMapping("/trips/new")
    public String createItinerary() {
        return "redirect:/itineraries/new";
    }

    /** The real SCR-12 page is served by ItineraryController; older links (chat, suggestions) still use this address. */
    @GetMapping("/trips/{tripId}")
    public String itineraryDetail(@PathVariable Long tripId) {
        return "redirect:/itineraries/" + tripId;
    }

    /** Calendar and reminders are out of scope (LI); the old mockup address opens the itinerary instead. */
    @GetMapping("/trips/{tripId}/reminders")
    public String routeReminders(@PathVariable Long tripId) {
        return "redirect:/itineraries/" + tripId;
    }
}
