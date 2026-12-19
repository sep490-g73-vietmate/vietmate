package com.vietmate.place.dto;

/**
 * One result of a place search (SCR-14).
 *
 * @param rating      Google rating 1.0 – 5.0, null when the place has no rating
 * @param ratingCount number of Google reviews, null when unknown
 * @param type        localized primary type, e.g. "Quán cà phê"
 * @param openNow     null when Google does not know the opening hours
 */
public record PlaceSummary(String placeId, String name, String address, LatLng location,
                           Double rating, Integer ratingCount, String type, Boolean openNow, String businessStatus,
                           String openingHours) {

    public PlaceSummary(String placeId, String name, String address, LatLng location,
                        Double rating, Integer ratingCount, String type, Boolean openNow, String businessStatus) {
        this(placeId, name, address, location, rating, ratingCount, type, openNow, businessStatus, null);
    }

    public boolean closedPermanently() {
        return "CLOSED_PERMANENTLY".equals(businessStatus);
    }
}
