package com.vietmate.ai.service;

import com.vietmate.ai.dto.RegenerateScope;

/**
 * Centralized AI Coin burn & earn schedule (Earn-and-Burn Token Economy).
 */
public final class AiCoinPricing {

    public static final int SIGNUP_BONUS = 15;
    public static final int REWARD_ID_VERIFY = 30;
    public static final int DAILY_CHECKIN = 2;

    /** Longest trip the AI plans in one go (UC041); manual itineraries allow up to 30 days. */
    public static final int MAX_AI_DAYS = 10;

    public static final int COST_GENERATE_SHORT = 10;   // 1 - 3 days
    public static final int COST_GENERATE_LONG = 15;    // 4 - 10 days
    public static final int COST_REGENERATE_PART = 5;   // 1 session or 1 day
    public static final int COST_FIX_SUGGEST = 3;       // 3 - 5 nearby AI alternatives

    public static final int REWARD_ITINERARY_RATE = 5;
    public static final int MAX_ITINERARY_RATE_PER_DAY = 2;
    public static final int MIN_ITINERARY_COMMENT_LEN = 30;

    public static final int REWARD_PLACE_REVIEW_BASE = 5;
    public static final int REWARD_PLACE_REVIEW_BONUS = 3;
    public static final int MAX_PLACE_REVIEW_COINS_PER_TRIP = 25;
    public static final int MIN_PLACE_REVIEW_COMMENT_LEN = 40;

    public static final int REWARD_COMPANION_RATE = 5;
    public static final int MAX_COMPANION_COINS_PER_TRIP = 15;

    public static final int REWARD_SHARE_TRIP = 15;

    private AiCoinPricing() {
    }

    public static int costForGenerate(int days) {
        return days >= 4 ? COST_GENERATE_LONG : COST_GENERATE_SHORT;
    }

    public static int costForRegenerate(RegenerateScope scope, int tripDays) {
        if (scope != null && scope.isFullTrip()) {
            return costForGenerate(Math.max(1, tripDays));
        }
        return COST_REGENERATE_PART;
    }
}
