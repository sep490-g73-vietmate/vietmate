package com.vietmate.common.web;

import com.vietmate.discovery.dto.DiscoveryViews;
import com.vietmate.discovery.service.PublicTripService;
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

    private final PublicTripService publicTripService;

    public HomeController(PublicTripService publicTripService) {
        this.publicTripService = publicTripService;
    }

    /**
     * SCR-01 Landing Page (coded by Bắc). Links lead to sign-in, register and the public trip pages;
     * "Chuyến đi đang tuyển thành viên" lists the public trips that start soonest (UC006).
     */
    @GetMapping("/")
    public String landing(Model model) {
        List<DiscoveryViews.TripCard> openTrips;
        try {
            openTrips = publicTripService.search(new DiscoveryViews.Filter(null, null, null, null, null, "soon"), 0, null)
                    .getContent().stream().limit(OPEN_TRIP_LIMIT).toList();
        } catch (RuntimeException e) {
            openTrips = List.of();   // the landing page must open even when discovery fails
        }
        model.addAttribute("openTrips", openTrips);
        return "common/landing";
    }
}
