package com.vietmate.place.controller;

import com.vietmate.member.service.CurrentUserService;
import com.vietmate.place.dto.PlaceSearchForm;
import com.vietmate.place.dto.PlaceSummary;
import com.vietmate.place.dto.TravelMode;
import com.vietmate.place.dto.TripRouteView;
import com.vietmate.place.service.PlaceRuleException;
import com.vietmate.place.service.PlaceService;
import com.vietmate.place.service.TripRouteService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/**
 * SCR-16 Trip Route & Travel Time (FE-03, UC058). Owner: Tỉnh.
 * Shows the ordered stops of a selected itinerary day on Google Maps, draws the route polyline,
 * and displays distance and travel duration for each leg according to the selected transport mode.
 */
@Controller
public class TripRouteController {

    private final TripRouteService tripRouteService;
    private final CurrentUserService currentUserService;
    private final PlaceService placeService;
    private final String browserKey;

    public TripRouteController(TripRouteService tripRouteService,
                               CurrentUserService currentUserService,
                               @Value("${vietmate.maps.browser-key:}") String browserKey) {
        this(tripRouteService, currentUserService, null, browserKey);
    }

    @Autowired
    public TripRouteController(TripRouteService tripRouteService,
                               CurrentUserService currentUserService,
                               PlaceService placeService,
                               @Value("${vietmate.maps.browser-key:}") String browserKey) {
        this.tripRouteService = tripRouteService;
        this.currentUserService = currentUserService;
        this.placeService = placeService;
        this.browserKey = browserKey;
    }

    public String viewRoute(Long tripId,
                            Integer day,
                            TravelMode mode,
                            Authentication auth,
                            Model model) {
        return viewRoute(tripId, day, mode, null, null, null, null, auth, model);
    }

    @GetMapping({"/itineraries/{tripId}/route", "/trips/{tripId}/route"})
    public String viewRoute(@PathVariable Long tripId,
                            @RequestParam(required = false) Integer day,
                            @RequestParam(defaultValue = "DRIVE") TravelMode mode,
                            @RequestParam(required = false) String q,
                            @RequestParam(required = false) String type,
                            @RequestParam(required = false) Double minRating,
                            @RequestParam(required = false) Boolean openNow,
                            Authentication auth,
                            Model model) {
        Long userId = currentUserService.requireUserId(auth.getName());
        TripRouteView routeView = tripRouteService.dayRoute(tripId, userId, day, mode);
        Long selectedDayId = routeView.days() == null ? null : routeView.days().stream()
                .filter(d -> d.dayNumber() == routeView.selectedDay())
                .map(TripRouteView.DayTab::dayId)
                .findFirst()
                .orElseGet(() -> routeView.days().isEmpty() ? null : routeView.days().get(0).dayId());

        PlaceSearchForm searchForm = new PlaceSearchForm(q, type, minRating, openNow, null, null);
        model.addAttribute("routeView", routeView);
        model.addAttribute("selectedDayId", selectedDayId);
        model.addAttribute("modes", TravelMode.values());
        model.addAttribute("types", PlaceSearchForm.TYPES);
        model.addAttribute("searchForm", searchForm);
        model.addAttribute("browserKey", browserKey);

        if (placeService != null && (searchForm.hasQuery() || (type != null && !type.isBlank()))) {
            try {
                String effectiveQ = buildContextualQuery(q, routeView.destination());
                PlaceSearchForm contextualForm = new PlaceSearchForm(effectiveQ, type, minRating, openNow, null, null);
                List<PlaceSummary> searchResults = placeService.search(contextualForm);
                model.addAttribute("searchResults", searchResults);
            } catch (PlaceRuleException e) {
                model.addAttribute("searchError", e.getMessage());
            }
        }
        return "place/trip-route";
    }

    private static String buildContextualQuery(String q, String destination) {
        String trimmedQ = q == null ? "" : q.trim();
        String trimmedDest = destination == null ? "" : destination.trim();
        if (trimmedQ.isEmpty()) {
            return trimmedDest;
        }
        if (!trimmedDest.isEmpty() && !trimmedQ.toLowerCase().contains(trimmedDest.toLowerCase())) {
            return trimmedQ + " " + trimmedDest;
        }
        return trimmedQ;
    }
}

