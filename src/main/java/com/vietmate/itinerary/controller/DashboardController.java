package com.vietmate.itinerary.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Pages of the itinerary module (SCR-10). Owner: Bắc.
 * Each method only returns its view built from the mockups.
 */
@Controller
public class DashboardController {

    /** SCR-10 Traveler Dashboard – UC18. TODO: load the view data and add the POST handlers. */
    @GetMapping("/dashboard")
    public String dashboard() {
        return "itinerary/dashboard";
    }
}
