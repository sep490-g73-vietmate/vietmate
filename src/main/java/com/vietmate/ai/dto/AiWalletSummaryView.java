package com.vietmate.ai.dto;

import com.vietmate.ai.entity.AiCoinTxType;

import java.time.LocalDateTime;
import java.util.List;

public record AiWalletSummaryView(
        int balance,
        int lifetimeEarned,
        int lifetimeSpent,
        boolean checkedInToday,
        boolean accountVerified,
        List<UnratedAiTrip> unratedAiTrips,
        List<ReviewablePlace> reviewablePlaces,
        int claimableCommunityCoins,
        int claimableCommunityCount,
        List<TxItem> transactions
) {
    public AiWalletSummaryView(
            int balance,
            int lifetimeEarned,
            int lifetimeSpent,
            boolean checkedInToday,
            List<UnratedAiTrip> unratedAiTrips,
            List<ReviewablePlace> reviewablePlaces,
            int claimableCommunityCoins,
            int claimableCommunityCount,
            List<TxItem> transactions) {
        this(balance, lifetimeEarned, lifetimeSpent, checkedInToday, false,
                unratedAiTrips, reviewablePlaces, claimableCommunityCoins, claimableCommunityCount, transactions);
    }
    public record UnratedAiTrip(
            Long tripId,
            String title,
            String destination,
            int dayCount
    ) { }

    public record ReviewablePlace(
            Long tripId,
            String tripTitle,
            Long activityId,
            String googlePlaceId,
            String placeName,
            String address
    ) { }

    public record TxItem(
            Long id,
            AiCoinTxType type,
            int amount,
            int balanceAfter,
            Long tripId,
            String note,
            LocalDateTime createdAt
    ) { }
}
