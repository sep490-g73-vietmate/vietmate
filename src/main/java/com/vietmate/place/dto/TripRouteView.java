package com.vietmate.place.dto;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * Data for SCR-16 Trip Route & Travel Time (UC058, FE-03).
 * Displays stops of a selected itinerary day in sequence order, route polylines,
 * per-leg distance and duration, and fallback warnings when a road route is unavailable.
 */
public record TripRouteView(
        Long tripId,
        String tripTitle,
        String destination,
        int selectedDay,
        LocalDate selectedDate,
        TravelMode mode,
        List<DayTab> days,
        List<Stop> stops,
        int missingPoints,
        List<Leg> legs,
        int totalDistanceMeters,
        int totalDurationMinutes,
        List<String> warnings,
        String mapsError
) {
    public String totalDistanceText() {
        if (totalDistanceMeters < 1000) {
            return totalDistanceMeters + " m";
        }
        return String.format("%.1f km", totalDistanceMeters / 1000.0).replace('.', ',');
    }

    public String totalDurationText() {
        if (totalDurationMinutes < 60) {
            return totalDurationMinutes + " phút";
        }
        return String.format("%d giờ %02d phút", totalDurationMinutes / 60, totalDurationMinutes % 60);
    }

    public record DayTab(
            Long dayId,
            int dayNumber,
            LocalDate date,
            int stopCount,
            int totalActivities
    ) { }

    public record Stop(
            int order,
            int sequence,
            String name,
            String address,
            double latitude,
            double longitude,
            LocalTime startTime,
            LocalTime endTime
    ) { }

    public record Leg(
            int index,
            Stop from,
            Stop to,
            int distanceMeters,
            int durationMinutes,
            String encodedPolyline,
            boolean straightLine,
            String warning
    ) {
        public String distanceText() {
            if (straightLine) {
                return "Đường thẳng";
            }
            if (distanceMeters < 1000) {
                return distanceMeters + " m";
            }
            return String.format("%.1f km", distanceMeters / 1000.0).replace('.', ',');
        }

        public String durationText() {
            if (straightLine) {
                return "Không có đường bộ";
            }
            if (durationMinutes < 60) {
                return durationMinutes + " phút";
            }
            return String.format("%d giờ %02d phút", durationMinutes / 60, durationMinutes % 60);
        }
    }
}
