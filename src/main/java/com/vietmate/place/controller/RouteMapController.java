package com.vietmate.place.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * Pages of the place module (SCR-30). Owner: Tỉnh.
 * Each method only returns its view built from the mockups.
 */
@Controller
public class RouteMapController {

    /** SCR-30 Route Map & Live Location – UC58, UC59, UC60. TODO: load the view data and add the POST handlers. */
    @GetMapping("/trips/{tripId}/group/map")
    public String routeMap(@PathVariable Long tripId) {
        return "place/route-map";
    }
}
