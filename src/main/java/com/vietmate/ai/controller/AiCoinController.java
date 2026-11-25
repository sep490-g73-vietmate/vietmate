package com.vietmate.ai.controller;

import com.vietmate.ai.dto.AiItineraryRatingForm;
import com.vietmate.ai.dto.AiPlaceReviewForm;
import com.vietmate.ai.service.AiCoinService;
import com.vietmate.ai.service.AiRuleException;
import com.vietmate.member.service.CurrentUserService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.NoSuchElementException;

/**
 * AI Coin Center, daily check-in, post-generation AI itinerary rating, and post-trip place reviews.
 */
@Controller
public class AiCoinController {

    private final AiCoinService aiCoinService;
    private final CurrentUserService currentUserService;

    public AiCoinController(AiCoinService aiCoinService, CurrentUserService currentUserService) {
        this.aiCoinService = aiCoinService;
        this.currentUserService = currentUserService;
    }

    @GetMapping("/ai/coins")
    public String coinCenter(Authentication auth, Model model) {
        Long userId = currentUserService.requireUserId(auth.getName());
        model.addAttribute("wallet", aiCoinService.walletSummary(userId));
        if (!model.containsAttribute("placeReviewForm")) {
            model.addAttribute("placeReviewForm", new AiPlaceReviewForm());
        }
        return "ai/coins";
    }

    @PostMapping("/ai/coins/checkin")
    public String dailyCheckin(Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        try {
            int earned = aiCoinService.claimDailyCheckin(userId);
            ra.addFlashAttribute("successMessage", "🎁 Điểm danh thành công! Bạn vừa nhận được +" + earned + " Xu AI.");
        } catch (AiRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/ai/coins";
    }

    @PostMapping("/ai/coins/claim-community")
    public String claimCommunityRewards(Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        try {
            int earned = aiCoinService.claimPendingCommunityRewards(userId);
            if (earned > 0) {
                ra.addFlashAttribute("successMessage",
                        "🎉 Đã nhận +" + earned + " Xu AI từ đánh giá bạn đồng hành & chia sẻ chuyến đi mẫu!");
            } else {
                ra.addFlashAttribute("errorMessage", "Hiện chưa có khoản thưởng cộng đồng mới nào cần nhận.");
            }
        } catch (AiRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/ai/coins";
    }

    @PostMapping("/itineraries/{tripId}/ai-rating")
    public String rateAiItinerary(@PathVariable Long tripId,
                                  @ModelAttribute AiItineraryRatingForm form,
                                  Authentication auth,
                                  RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        try {
            int earned = aiCoinService.rateAiItinerary(userId, tripId, form);
            if (earned > 0) {
                ra.addFlashAttribute("successMessage",
                        "🌟 Cảm ơn đánh giá của bạn! Hệ thống đã cộng +" + earned + " Xu AI vào ví của bạn.");
            } else {
                ra.addFlashAttribute("successMessage",
                        "🌟 Đã ghi nhận đánh giá lịch trình AI của bạn (đã đạt trần nhận thưởng đánh giá lịch trình hôm nay).");
            }
        } catch (AiRuleException | NoSuchElementException e) {
            ra.addFlashAttribute("errorMessage", e instanceof AiRuleException ? e.getMessage() : "Không tìm thấy chuyến đi hoặc địa điểm này.");
        }
        return "redirect:/itineraries/" + tripId;
    }

    @PostMapping("/ai/coins/place-review")
    public String submitPlaceReview(@ModelAttribute AiPlaceReviewForm form,
                                    Authentication auth,
                                    RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        try {
            int earned = aiCoinService.reviewCompletedTripPlace(userId, form);
            if (earned > 0) {
                ra.addFlashAttribute("successMessage",
                        "🎉 Cảm ơn review thực tế của bạn! Bạn vừa nhận được +" + earned + " Xu AI.");
            } else {
                ra.addFlashAttribute("successMessage",
                        "Đã lưu review thực tế của bạn (đã đạt trần 25 Xu/chuyến đi).");
            }
        } catch (AiRuleException | NoSuchElementException e) {
            ra.addFlashAttribute("errorMessage", e instanceof AiRuleException ? e.getMessage() : "Không tìm thấy chuyến đi hoặc địa điểm này.");
        }
        return "redirect:/ai/coins";
    }
}
