package com.vietmate.history.controller;

import com.vietmate.common.exception.BusinessException;
import com.vietmate.history.dto.*;
import com.vietmate.history.service.HistoryService;
import com.vietmate.itinerary.service.TripPublishService;
import com.vietmate.member.service.CurrentUserService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.security.Principal;
import java.util.List;

/**
 * Controller for history module (SCR-32, SCR-33, SCR-35).
 * UC055 (Trip History), UC056 (Trip History Details), UC067 (Evaluate
 * Companions),
 * UC117 (Share Recommended Trip), UC118 (Unshare Recommended Trip).
 * Owner: Long (Iteration 3).
 */
@Controller
public class HistoryController {

    private final HistoryService historyService;
    private final MessageSource messageSource;
    private final TripPublishService tripPublishService;
    private final CurrentUserService currentUserService;

    @Autowired
    public HistoryController(HistoryService historyService,
            @Autowired(required = false) MessageSource messageSource,
            TripPublishService tripPublishService, CurrentUserService currentUserService) {
        this.historyService = historyService;
        this.tripPublishService = tripPublishService;
        this.currentUserService = currentUserService;
        this.messageSource = messageSource;
    }

    private String msg(String key, Object... args) {
        if (messageSource == null)
            return key;
        return messageSource.getMessage(key, args, LocaleContextHolder.getLocale());
    }

    /**
     * SCR-32: Displays the user's completed trips history (UC055).
     */
    @GetMapping("/history")
    public String tripHistory(@RequestParam(value = "tripId", required = false) Long tripId,
            Model model,
            Principal principal) {
        List<TripHistoryDto> trips = historyService.getTripHistory(principal.getName());
        model.addAttribute("trips", trips);
        model.addAttribute("totalTrips", trips.size());
        long totalCompanions = trips.stream().mapToLong(TripHistoryDto::getMemberCount).sum();
        model.addAttribute("totalCompanions", totalCompanions);

        TripHistoryDto selectedTrip = null;
        if (!trips.isEmpty()) {
            Long targetId = (tripId != null) ? tripId : trips.get(0).getId();
            try {
                selectedTrip = historyService.getTripHistoryDetail(targetId, principal.getName());
            } catch (Exception ignored) {
                selectedTrip = trips.get(0);
            }
        }
        model.addAttribute("selectedTrip", selectedTrip);
        if (selectedTrip != null) {
            model.addAttribute("isRecommended", historyService.isTripRecommended(selectedTrip.getId()));
            try {
                model.addAttribute("companions",
                        historyService.getCompanionReviews(selectedTrip.getId(), principal.getName()));
            } catch (Exception ignored) {
            }
        }
        model.addAttribute("shareForm", new ShareRecommendedTripRequest());
        return "history/trip-history";
    }

    /**
     * SCR-35: Displays companion review page for a completed trip (UC067).
     */
    @GetMapping("/trips/{tripId}/reviews")
    public String evaluateCompanions(@PathVariable Long tripId, Model model, Principal principal) {
        try {
            TripHistoryDto trip = historyService.getTripHistoryDetail(tripId, principal.getName());
            List<CompanionReviewDto> reviews = historyService.getCompanionReviews(tripId, principal.getName());
            model.addAttribute("trip", trip);
            model.addAttribute("reviews", reviews);
            model.addAttribute("tripId", tripId);
            model.addAttribute("reviewForm", new CreateReviewRequest());
            return "history/evaluate-companions";
        } catch (BusinessException | AccessDeniedException ex) {
            model.addAttribute("errorMessage", ex.getMessage());
            return "redirect:/history";
        }
    }

    /**
     * Form submission for companion review (UC067, GBR-14, DR-37, DR-38).
     */
    @PostMapping("/trips/{tripId}/reviews")
    public String submitReviewForm(@PathVariable Long tripId,
            @Valid @ModelAttribute("reviewForm") CreateReviewRequest request,
            BindingResult bindingResult,
            Principal principal,
            RedirectAttributes redirectAttributes) {
        if (bindingResult.hasErrors()) {
            String error = bindingResult.getAllErrors().get(0).getDefaultMessage();
            redirectAttributes.addFlashAttribute("errorMessage", error);
            return "redirect:/trips/" + tripId + "/reviews";
        }

        try {
            historyService.submitCompanionReview(tripId, principal.getName(), request);
            redirectAttributes.addFlashAttribute("successMessage", msg("history.review.success"));
        } catch (BusinessException | AccessDeniedException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }

        return "redirect:/trips/" + tripId + "/reviews";
    }

    /**
     * REST endpoint for companion review (UC067).
     */
    @PostMapping(value = "/trips/{tripId}/reviews/api", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseBody
    public ResponseEntity<?> submitReviewApi(@PathVariable Long tripId,
            @Valid @RequestBody CreateReviewRequest request,
            Principal principal) {
        try {
            CompanionReviewDto created = historyService.submitCompanionReview(tripId, principal.getName(), request);
            return ResponseEntity.status(HttpStatus.CREATED).body(created);
        } catch (BusinessException | AccessDeniedException ex) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(java.util.Map.of("error", ex.getMessage()));
        }
    }

    /**
     * SCR-33: Displays community recommended trips (UC117, GBR-15, DR-48).
     */
    @GetMapping("/recommended-trips")
    public String recommendedTrips(@RequestParam(required = false) String tab, @RequestParam(required = false) String q,
            Model model) {
        List<RecommendedTripDto> all = historyService.getRecommendedTrips();
        List<RecommendedTripDto> samples = all.stream().filter(RecommendedTripDto::isOfficial).toList();
        List<RecommendedTripDto> shared = all.stream().filter(r -> !r.isOfficial()).toList();
        // the samples are shown first; without any of them the page opens on the trips of other travellers
        boolean showShared = "shared".equals(tab) || (tab == null && samples.isEmpty());
        String wanted = plain(q);
        List<RecommendedTripDto> filteredSamples = samples.stream()
                .filter(r -> wanted.isEmpty() || plain(r.getDestination() + " " + r.getTitle()).contains(wanted)).toList();
        List<RecommendedTripDto> filteredShared = shared.stream()
                .filter(r -> wanted.isEmpty() || plain(r.getDestination() + " " + r.getTitle()).contains(wanted)).toList();
        model.addAttribute("recommendedTrips", showShared ? filteredShared : filteredSamples);
        model.addAttribute("totalCount", filteredSamples.size() + filteredShared.size());
        model.addAttribute("sampleCount", filteredSamples.size());
        model.addAttribute("sharedCount", filteredShared.size());
        model.addAttribute("tab", showShared ? "shared" : "sample");
        model.addAttribute("q", q == null ? "" : q.trim());
        return "history/recommended-trips";
    }

    /** Lower case without Vietnamese marks, so "da lat" finds "Đà Lạt". */
    private static String plain(String s) {
        return s == null ? "" : java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
                .replace('đ', 'd').replace('Đ', 'D').toLowerCase(java.util.Locale.ROOT).trim();
    }

    /** UC117: anyone (also a Guest) reads the itinerary of a visible recommended trip; no expenses, members or contacts. */
    @GetMapping("/recommended-trips/{tripId}")
    public String recommendedTrip(@PathVariable Long tripId, Model model, Principal principal, RedirectAttributes ra) {
        if (!historyService.isRecommendedVisible(tripId)) {
            ra.addFlashAttribute("errorMessage", "Chuyến đi đề xuất này không còn được chia sẻ.");
            return "redirect:/recommended-trips";
        }
        model.addAttribute("it", tripPublishService.viewRecommended(tripId));
        model.addAttribute("recommendedTripId", tripId);
        // UC025: a signed-in user other than the person who shared it may report the recommended trip
        Long viewerId = principal == null ? null : currentUserService.requireUserId(principal.getName());
        RecommendedTripDto shown = historyService.getRecommendedTrips().stream()
                .filter(r -> tripId.equals(r.getTripId())).findFirst().orElse(null);
        Long sharedBy = shown == null ? null : shown.getSharedBy();
        boolean official = shown != null && shown.isOfficial();
        model.addAttribute("official", official);
        model.addAttribute("canReport", viewerId != null && !viewerId.equals(sharedBy) && !official);
        model.addAttribute("printable", false);
        return "itinerary/itinerary-shared";
    }

    /** UC050 from a recommended trip: a signed-in user copies it into a new draft itinerary of their own. */
    @PostMapping("/recommended-trips/{tripId}/copy")
    public String copyRecommendedTrip(@PathVariable Long tripId, Principal principal, RedirectAttributes ra) {
        if (principal == null) {
            return "redirect:/sign-in";
        }
        if (!historyService.isRecommendedVisible(tripId)) {
            ra.addFlashAttribute("errorMessage", "Chuyến đi đề xuất này không còn được chia sẻ.");
            return "redirect:/recommended-trips";
        }
        Long copyId = tripPublishService.copyRecommended(tripId, currentUserService.requireUserId(principal.getName()));
        ra.addFlashAttribute("successMessage", "Đã sao chép vào lịch trình của bạn. Hãy sửa lại cho hợp với nhóm mình.");
        return "redirect:/itineraries/" + copyId;
    }

    /**
     * Trip Owner shares completed trip as recommended trip (UC117).
     */
    @PostMapping("/trips/{tripId}/recommend")
    public String shareRecommendedTrip(@PathVariable Long tripId,
            @Valid @ModelAttribute ShareRecommendedTripRequest request,
            BindingResult bindingResult,
            Principal principal,
            RedirectAttributes redirectAttributes) {
        if (bindingResult.hasErrors()) {
            String error = bindingResult.getAllErrors().get(0).getDefaultMessage();
            redirectAttributes.addFlashAttribute("errorMessage", error);
            return "redirect:/history?tripId=" + tripId;
        }

        try {
            historyService.shareRecommendedTrip(tripId, principal.getName(), request);
            redirectAttributes.addFlashAttribute("successMessage", msg("history.recommend.success"));
        } catch (BusinessException | AccessDeniedException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }

        return "redirect:/history?tripId=" + tripId;
    }

    /**
     * Trip Owner unshares recommended trip (UC118).
     */
    @PostMapping("/trips/{tripId}/unrecommend")
    public String unshareRecommendedTrip(@PathVariable Long tripId,
                                         Principal principal,
                                         RedirectAttributes redirectAttributes) {
        try {
            historyService.unshareRecommendedTrip(tripId, principal.getName());
            redirectAttributes.addFlashAttribute("successMessage", msg("history.unrecommend.success"));
        } catch (BusinessException | AccessDeniedException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }

        return "redirect:/history?tripId=" + tripId;
    }


    /**
     * SCR-34 Export and Share: PDF and share link are on the itinerary page.
     */
    @GetMapping("/trips/{tripId}/export")
    public String exportShare(@PathVariable Long tripId) {
        return "redirect:/itineraries/" + tripId;
    }
}
