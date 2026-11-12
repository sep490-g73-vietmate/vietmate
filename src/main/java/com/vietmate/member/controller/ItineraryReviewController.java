package com.vietmate.member.controller;

import com.vietmate.member.service.CurrentUserService;
import com.vietmate.member.service.ItineraryReviewService;
import com.vietmate.member.service.MemberRuleException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** SCR-45 Itinerary Group Review (UC059, UC060, UC103, GBR-22). Owner: Bắc. */
@Controller
public class ItineraryReviewController {

    private final ItineraryReviewService reviewService;
    private final CurrentUserService currentUserService;

    public ItineraryReviewController(ItineraryReviewService reviewService, CurrentUserService currentUserService) {
        this.reviewService = reviewService;
        this.currentUserService = currentUserService;
    }

    @GetMapping("/trips/{tripId}/review")
    public String page(@PathVariable Long tripId, Authentication auth, Model model) {
        Long userId = currentUserService.requireUserId(auth.getName());
        model.addAttribute("page", reviewService.page(tripId, userId));
        return "member/itinerary-review";
    }

    @PostMapping("/trips/{tripId}/review/submit")
    public String submit(@PathVariable Long tripId, Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        return run(tripId, ra, "Đã gửi lịch trình cho nhóm duyệt.", () -> reviewService.submit(tripId, userId));
    }

    @PostMapping("/trips/{tripId}/review/approve")
    public String approve(@PathVariable Long tripId, Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        return run(tripId, ra, "Bạn đã đồng ý lịch trình.", () -> reviewService.approve(tripId, userId));
    }

    @PostMapping("/trips/{tripId}/review/request-changes")
    public String requestChanges(@PathVariable Long tripId, @RequestParam(required = false) String reason, Authentication auth,
                                 RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        return run(tripId, ra, "Đã gửi yêu cầu sửa cho chủ chuyến.", () -> reviewService.requestChanges(tripId, userId, reason));
    }

    private static String run(Long tripId, RedirectAttributes ra, String success, Runnable action) {
        try {
            action.run();
            ra.addFlashAttribute("successMessage", success);
        } catch (MemberRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/trips/" + tripId + "/review";
    }
}
