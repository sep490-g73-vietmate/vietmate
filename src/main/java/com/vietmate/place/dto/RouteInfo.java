package com.vietmate.place.dto;

/**
 * A route computed by Routes API (API-03).
 *
 * @param distanceMeters  length of the route
 * @param durationMinutes travel time rounded up to whole minutes
 * @param encodedPolyline Google encoded polyline for drawing the route on the map
 */
public record RouteInfo(int distanceMeters, int durationMinutes, String encodedPolyline, TravelMode mode) {

    /** "850 m" or "12,4 km". */
    public String distanceText() {
        if (distanceMeters < 1000) {
            return distanceMeters + " m";
        }
        return String.format("%.1f km", distanceMeters / 1000.0).replace('.', ',');
    }

    /** "25 phút" or "1 giờ 05 phút". */
    public String durationText() {
        if (durationMinutes < 60) {
            return durationMinutes + " phút";
        }
        return String.format("%d giờ %02d phút", durationMinutes / 60, durationMinutes % 60);
    }
}
