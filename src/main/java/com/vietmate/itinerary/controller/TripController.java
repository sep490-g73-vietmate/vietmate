package com.vietmate.itinerary.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * Pages of the itinerary module (SCR-11, SCR-12, SCR-13, SCR-16). Owner: Bắc.
 * Each method only returns its view built from the mockups.
 */
@Controller
public class TripController {

    /** SCR-11 Itinerary Creation – UC14 (UC15 by the ai module). TODO: load the view data and add the POST handlers. */
    @GetMapping("/trips/new")
    public String createItinerary() {
        return "itinerary/create-itinerary";
    }

    /** SCR-12 Itinerary Details – UC19, UC25, UC26, UC30, UC31, UC32 (UC24, UC29 by the ai module). TODO: load the view data and add the POST handlers. */
    @GetMapping("/trips/{tripId}")
    public String itineraryDetail(@PathVariable Long tripId) {
        return "itinerary/itinerary-detail";
    }

    /** SCR-13 Budget & Booking Files – UC20, UC21. TODO: load the view data and add the POST handlers. */
    @GetMapping("/trips/{tripId}/budget")
    public String budgetFiles(@PathVariable Long tripId) {
        return "itinerary/budget-files";
    }

    /** SCR-16 Route, Calendar & Reminders – UC22, UC23 (UC28 by the place module). TODO: load the view data and add the POST handlers. */
    @GetMapping("/trips/{tripId}/route")
    public String routeReminders(@PathVariable Long tripId) {
        return "itinerary/route-reminders";
    }
}
