package com.vietmate.place.controller;

import com.vietmate.member.service.CurrentUserService;
import com.vietmate.place.dto.TravelMode;
import com.vietmate.place.dto.TripRouteView;
import com.vietmate.place.service.TripRouteService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * SCR-16 Trip Route & Travel Time (FE-03, UC058). Owner: Tỉnh.
 * Shows the ordered stops of a selected itinerary day on Google Maps, draws the route polyline,
 * and displays distance and travel duration for each leg according to the selected transport mode.
 */
@Controller
public class TripRouteController {

    private final TripRouteService tripRouteService;
    private final CurrentUserService currentUserService;
    private final String browserKey;

    public TripRouteController(TripRouteService tripRouteService,
                               CurrentUserService currentUserService,
                               @Value("${vietmate.maps.browser-key:}") String browserKey) {
        this.tripRouteService = tripRouteService;
        this.currentUserService = currentUserService;
        this.browserKey = browserKey;
    }

    @GetMapping({"/itineraries/{tripId}/route", "/trips/{tripId}/route"})
    public String viewRoute(@PathVariable Long tripId,
                            @RequestParam(required = false) Integer day,
                            @RequestParam(defaultValue = "DRIVE") TravelMode mode,
                            Authentication auth,
                            Model model) {
        Long userId = currentUserService.requireUserId(auth.getName());
        TripRouteView routeView = tripRouteService.dayRoute(tripId, userId, day, mode);
        model.addAttribute("routeView", routeView);
        model.addAttribute("modes", TravelMode.values());
        model.addAttribute("browserKey", browserKey);
        return "place/trip-route";
    }
}

