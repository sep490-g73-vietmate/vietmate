package com.vietmate.ai.dto;

import java.util.List;

/**
 * Rich restaurant or hotel suggestion shown when the user clicks an unselected meal/lodging slot
 * or clicks "Sửa" to compare alternatives, complete with comparison highlights and "Xem đặc điểm" explanation.
 */
public record PlaceChoiceOption(
        String placeId,
        String name,
        String category,
        String typeLabel,
        String address,
        Double latitude,
        Double longitude,
        String ratingLabel,
        String openHours,
        long estimatedGroupCost,
        String costLabel,
        Double distanceFromPrevKm,
        Integer travelFromPrevMinutes,
        List<String> highlights,
        String recommendationReason,
        String googleMapsUrl
) {
    public PlaceChoiceOption {
        highlights = highlights == null ? List.of() : List.copyOf(highlights);
    }
}
