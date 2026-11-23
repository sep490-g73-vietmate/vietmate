package com.vietmate.itinerary.service;

import com.vietmate.itinerary.dto.BudgetView;
import com.vietmate.itinerary.entity.BudgetCategory;

import java.util.Map;

/** UC102 Set Budget per Category. Owner: Bắc. */
public interface BudgetService {

    /**
     * Every member sees the plan; actual spending per category comes from the expense module (UC097).
     *
     * @param actual sum of the group expenses per category name (FOOD, TRANSPORT, …); missing = 0
     */
    BudgetView view(Long tripId, Long userId, Map<String, Long> actual);

    /**
     * Only the Trip Owner sets the plan (BR-02) while the trip is not COMPLETED; a blank or 0 amount removes the category.
     *
     * @throws ItineraryRuleException when an amount is negative, not a whole number or larger than 999,999,999,999
     */
    void save(Long tripId, Long userId, Map<BudgetCategory, String> amounts);
}
