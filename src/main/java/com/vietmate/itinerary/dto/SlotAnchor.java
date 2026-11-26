package com.vietmate.itinerary.dto;

import com.vietmate.itinerary.entity.ActivityType;

import java.math.BigDecimal;
import java.util.Set;

/**
 * Where to look for real restaurants / hotels for a meal or overnight card (UC044 nearby suggestions):
 * the stop with coordinates right before the card (for a breakfast at the start of a day: the last stop of the
 * day before, usually the chosen lodging), or the first stop after it when there is none before.
 *
 * @param kind           MEAL or STAY
 * @param slotLabel      the generic name of the card, e.g. "Ăn trưa", "Về chỗ nghỉ"
 * @param anchorName     name of the stop the search is centred on
 * @param usedPlaceIds   place ids already in the trip (not suggested again)
 * @param vegetarian     the trip asked for vegetarian meals
 */
public record SlotAnchor(Long tripId, Long activityId, ActivityType kind, String slotLabel, String destination,
                         String anchorName, BigDecimal latitude, BigDecimal longitude, Set<String> usedPlaceIds,
                         boolean vegetarian) {

    public boolean hasAnchor() {
        return latitude != null && longitude != null;
    }
}
