package com.vietmate.history.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * Pages of the history module (SCR-32, SCR-33, SCR-34, SCR-35). Owner: Ánh.
 * Each method only returns its view built from the mockups.
 */
@Controller
public class HistoryController {

    /** SCR-32 Trip History – UC65, UC66, UC72. TODO: load the view data and add the POST handlers. */
    @GetMapping("/history")
    public String tripHistory() {
        return "history/trip-history";
    }

    /**
     * SCR-33 Recommended Trips – UC68, UC69, UC70, UC71 (iteration 3).
     * Until the page is built, links to it lead to the public trips instead of the static mockup.
     */
    @GetMapping("/recommended-trips")
    public String recommendedTrips() {
        return "redirect:/discover";
    }

    /** SCR-34 Export & Share – UC73, UC74. TODO: load the view data and add the POST handlers. */
    @GetMapping("/trips/{tripId}/export")
    public String exportShare(@PathVariable Long tripId) {
        return "history/export-share";
    }

    /** SCR-35 Evaluate Trip Companions – UC67. TODO: load the view data and add the POST handlers. */
    @GetMapping("/trips/{tripId}/reviews")
    public String evaluateCompanions(@PathVariable Long tripId) {
        return "history/evaluate-companions";
    }
}
