package com.vietmate.ai.service;

import com.vietmate.ai.dto.AiItineraryRatingForm;
import com.vietmate.ai.dto.AiPlaceReviewForm;
import com.vietmate.ai.dto.AiWalletSummaryView;
import com.vietmate.ai.entity.AiCoinTxType;
import com.vietmate.ai.entity.AiItineraryRating;

import java.util.Optional;

public interface AiCoinService {

    int getBalance(Long userId);

    void requireBalance(Long userId, int requiredCoins);

    void spend(Long userId, int coins, AiCoinTxType type, Long tripId, String idempotencyKey, String note);

    void refund(Long userId, int coins, Long tripId, String idempotencyKey, String note);

    int claimDailyCheckin(Long userId);

    int grantVerificationBonusIfEligible(Long userId);

    int rateAiItinerary(Long userId, Long tripId, AiItineraryRatingForm form);

    int reviewCompletedTripPlace(Long userId, AiPlaceReviewForm form);

    int claimPendingCommunityRewards(Long userId);

    boolean canRateAiTrip(Long userId, Long tripId);

    Optional<AiItineraryRating> findItineraryRating(Long userId, Long tripId);

    AiWalletSummaryView walletSummary(Long userId);
}
