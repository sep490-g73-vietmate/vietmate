package com.vietmate.itinerary.controller;

import com.vietmate.account.service.ProfileService;
import com.vietmate.discovery.service.PublicTripService;
import com.vietmate.itinerary.dto.ItinerarySummary;
import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.itinerary.service.ItineraryService;
import com.vietmate.member.service.CurrentUserService;
import com.vietmate.notification.service.NotificationService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.function.Supplier;

/**
 * SCR-10 Traveler Dashboard, shown as "Lịch trình của tôi" (UC012). Owner: Bắc.
 * W14 (Bắc 09/12): the old My Itineraries page is merged in – the full list is on this page,
 * the counters filter it; GET /itineraries forwards here (view=all).
 * Layout of the iteration 1 Figma mockup; every block shows real data
 * (upcoming trips and draft itineraries UC012, notifications UC018, favourites UC051).
 * Preparation progress and companions of the mockup are not in the SRS and are left out.
 */
@Controller
public class DashboardController {

    private static final int UPCOMING_LIMIT = 3;
    private static final int DRAFT_LIMIT = 6;
    private static final int NOTIFICATION_LIMIT = 5;

    private final ItineraryService itineraryService;
    private final NotificationService notificationService;
    private final ProfileService profileService;
    private final PublicTripService publicTripService;
    private final CurrentUserService currentUserService;

    public DashboardController(ItineraryService itineraryService, NotificationService notificationService,
                               ProfileService profileService, PublicTripService publicTripService,
                               CurrentUserService currentUserService) {
        this.itineraryService = itineraryService;
        this.notificationService = notificationService;
        this.profileService = profileService;
        this.publicTripService = publicTripService;
        this.currentUserService = currentUserService;
    }

    @GetMapping("/dashboard")
    public String dashboard(@RequestParam(required = false) String view, Authentication auth, Model model) {
        if (auth.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()))) {
            return "redirect:/admin";   // the Admin has no trips; the Admin dashboard is SCR-36
        }
        Long userId = currentUserService.requireUserId(auth.getName());
        List<ItinerarySummary> mine = itineraryService.listMine(userId);
        LocalDate today = LocalDate.now();
        List<ItinerarySummary> upcoming = mine.stream()
                .filter(i -> i.status() == TripStatus.UPCOMING || i.status() == TripStatus.ONGOING)
                .filter(i -> !i.hasDates() || !i.endDate().isBefore(today))
                .sorted(Comparator.comparing(ItinerarySummary::startDate, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        List<ItinerarySummary> drafts = mine.stream().filter(i -> i.status() == TripStatus.DRAFT).toList();

        model.addAttribute("fullName", orNull(() -> profileService.getProfileView(auth.getName()).getFullName()));
        model.addAttribute("itineraries", mine);
        model.addAttribute("memberCount", mine.stream().filter(i -> !i.owner()).count());
        model.addAttribute("view", view);
        model.addAttribute("hasItineraries", !mine.isEmpty());
        model.addAttribute("itineraryCount", mine.size());
        model.addAttribute("upcomingCount", upcoming.size());
        model.addAttribute("upcoming", upcoming.stream().limit(UPCOMING_LIMIT).toList());
        model.addAttribute("draftCount", drafts.size());
        model.addAttribute("drafts", drafts.stream().limit(DRAFT_LIMIT).toList());
        model.addAttribute("completedCount", mine.stream().filter(i -> i.status() == TripStatus.COMPLETED).count());
        model.addAttribute("favoriteCount", orNull(() -> publicTripService.favorites(userId).size()));
        model.addAttribute("notifications",
                notificationService.list(userId, 0).stream().limit(NOTIFICATION_LIMIT).toList());
        model.addAttribute("today", today);
        return "itinerary/dashboard";
    }

    /** A block of another module must not break the dashboard. */
    private static <T> T orNull(Supplier<T> value) {
        try {
            return value.get();
        } catch (RuntimeException e) {
            return null;
        }
    }
}
