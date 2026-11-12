package com.vietmate.common.web;

import com.vietmate.discovery.dto.DiscoveryViews;
import com.vietmate.discovery.service.PublicTripService;
import com.vietmate.place.service.PlaceStatsService;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.util.List;

/**
 * Pages of the common module (SCR-01). Keeper: Tỉnh.
 */
@Controller
public class HomeController {

    private static final int OPEN_TRIP_LIMIT = 3;
    private static final int TOP_DESTINATIONS = 8;

    private final PublicTripService publicTripService;
    private final PlaceStatsService placeStatsService;

    public HomeController(PublicTripService publicTripService, PlaceStatsService placeStatsService) {
        this.publicTripService = publicTripService;
        this.placeStatsService = placeStatsService;
    }

    /**
     * SCR-01 Landing Page (coded by Bắc, redone W10-3.16): an intro whose main button leads to creating
     * your own trip (a guest signs in first and comes back, UC003), then how VietMate works, the public
     * trips that start soonest (UC006), the destinations of the place database and the group features.
     */
    @GetMapping("/")
    public String landing(Model model) {
        List<DiscoveryViews.TripCard> openTrips;
        long openTripCount;
        try {
            Page<DiscoveryViews.TripCard> page = publicTripService.search(
                    new DiscoveryViews.Filter(null, null, null, null, null, "soon"), 0, null);
            openTrips = page.getContent().stream().limit(OPEN_TRIP_LIMIT).toList();
            openTripCount = page.getTotalElements();
        } catch (RuntimeException e) {
            openTrips = List.of();   // the landing page must open even when discovery fails
            openTripCount = 0;
        }
        PlaceStatsService.Stats stats;
        try {
            stats = placeStatsService.stats(TOP_DESTINATIONS);
        } catch (RuntimeException e) {
            stats = PlaceStatsService.Stats.EMPTY;
        }
        model.addAttribute("openTrips", openTrips);
        model.addAttribute("openTripCount", openTripCount);
        model.addAttribute("stats", stats);
        return "common/landing";
    }
}
