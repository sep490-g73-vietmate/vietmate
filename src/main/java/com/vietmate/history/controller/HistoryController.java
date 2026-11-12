package com.vietmate.history.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * Pages of the history module (SCR-32, SCR-33, SCR-34, SCR-35). Keeper: Bắc, code: Long (iteration 3).
 * The pages are not built yet. Until then their addresses lead to the real page that already holds
 * the same information, instead of the static mockups with sample data (the mockup templates stay
 * in templates/history for iteration 3).
 */
@Controller
public class HistoryController {

    /** SCR-32 Trip History: finished trips are in the list of the user's itineraries (status "Đã kết thúc"). */
    @GetMapping("/history")
    public String tripHistory() {
        return "redirect:/itineraries";
    }

    /** SCR-33 Recommended Trips (iteration 3): the public trips. */
    @GetMapping("/recommended-trips")
    public String recommendedTrips() {
        return "redirect:/discover";
    }

    /** SCR-34 Export and Share: PDF and share link are on the itinerary page. */
    @GetMapping("/trips/{tripId}/export")
    public String exportShare(@PathVariable Long tripId) {
        return "redirect:/itineraries/" + tripId;
    }

    /** SCR-35 Evaluate Trip Companions (iteration 3): the member list. */
    @GetMapping("/trips/{tripId}/reviews")
    public String evaluateCompanions(@PathVariable Long tripId) {
        return "redirect:/trips/" + tripId + "/members";
    }
}
