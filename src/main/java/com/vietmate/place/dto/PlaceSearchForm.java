package com.vietmate.place.dto;

/**
 * Search box and filters of SCR-14. All filters are optional.
 *
 * @param type      Google place type: restaurant, cafe, tourist_attraction, lodging, museum, park, shopping_mall
 * @param minRating 0 – 5; only places rated at least this much
 * @param openNow   only places open at the moment
 * @param lat       with lng: results near this point are preferred
 */
public record PlaceSearchForm(String q, String type, Double minRating, Boolean openNow, Double lat, Double lng) {

    public static final java.util.List<String> TYPES =
            java.util.List.of("tourist_attraction", "restaurant", "cafe", "lodging", "museum", "park", "shopping_mall");

    public PlaceSearchForm {
        q = q == null ? null : q.trim();
        type = type == null || type.isBlank() ? null : type.trim();
    }

    public boolean hasQuery() {
        return q != null && !q.isEmpty();
    }

    public boolean onlyOpen() {
        return Boolean.TRUE.equals(openNow);
    }

    public LatLng near() {
        return lat == null || lng == null ? null : new LatLng(lat, lng);
    }
}
