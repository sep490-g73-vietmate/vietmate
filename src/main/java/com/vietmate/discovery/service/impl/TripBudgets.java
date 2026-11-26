package com.vietmate.discovery.service.impl;

import com.vietmate.discovery.service.MatchScoreService.BudgetRange;
import com.vietmate.itinerary.entity.Trip;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Budget range of one person of a trip (UC027, DR-11, W11-3.4). Since 17/11 a trip keeps budget_min / budget_max per
 * person; an older trip only has the group total, so its range is the total divided by the party size. A trip with
 * only an upper value has the range [max, max].
 */
public final class TripBudgets {

    private TripBudgets() {
    }

    public static BigDecimal max(Trip t) {
        if (t.getBudgetMax() != null) {
            return t.getBudgetMax();
        }
        if (t.getBudget() == null) {
            return null;
        }
        int party = t.getPartySize() == null ? 1 : Math.max(1, t.getPartySize());
        return t.getBudget().divide(BigDecimal.valueOf(party), 0, RoundingMode.HALF_UP);
    }

    public static BigDecimal min(Trip t) {
        return t.getBudgetMin() != null ? t.getBudgetMin() : max(t);
    }

    public static BudgetRange range(Trip t) {
        return t == null ? null : BudgetRange.of(min(t), max(t));
    }
}
