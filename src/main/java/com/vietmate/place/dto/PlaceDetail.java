package com.vietmate.place.dto;

import java.util.List;

/**
 * Place details (SCR-14). Every field except placeId and name may be null when Google has no data.
 *
 * @param weekdayHours opening hours as Google writes them, one line per day ("Thứ Hai: 07:00–22:00")
 * @param priceLevel   PRICE_LEVEL_FREE … PRICE_LEVEL_VERY_EXPENSIVE
 */
public record PlaceDetail(String placeId, String name, String address, LatLng location,
                          Double rating, Integer ratingCount, String type, Boolean openNow, String businessStatus,
                          String phone, String website, String googleMapsUri, String priceLevel, String summary,
                          List<String> weekdayHours) {

    public PlaceDetail {
        weekdayHours = weekdayHours == null ? List.of() : List.copyOf(weekdayHours);
    }
}
