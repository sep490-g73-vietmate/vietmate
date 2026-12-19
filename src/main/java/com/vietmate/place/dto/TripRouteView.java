package com.vietmate.place.dto;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Data for SCR-16 Trip Route & Travel Time (UC058, FE-03).
 * Displays stops of a selected itinerary day in sequence order, route
 * polylines,
 * per-leg distance and duration, and fallback warnings when a road route is
 * unavailable.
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
        String mapsError,
        List<TimelineItem> timelineItems) {
    public TripRouteView(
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
            String mapsError) {
        this(tripId, tripTitle, destination, selectedDay, selectedDate, mode, days, stops, missingPoints, legs,
                totalDistanceMeters, totalDurationMinutes, warnings, mapsError, List.of());
    }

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

    private static String encodeParam(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    private String googleTravelMode() {
        if (mode == null) {
            return "driving";
        }
        return switch (mode) {
            case WALK -> "walking";
            case TRANSIT -> "transit";
            case TWO_WHEELER -> "two-wheeler";
            default -> "driving";
        };
    }

    /** Multi-stop Google Maps URL for the selected day's route. */
    public String googleMapsRouteUrl() {
        if (stops != null && stops.size() >= 2) {
            String origin = encodeParam(stops.get(0).coordString());
            String dest = encodeParam(stops.get(stops.size() - 1).coordString());
            StringBuilder url = new StringBuilder("https://www.google.com/maps/dir/?api=1&origin=")
                    .append(origin)
                    .append("&destination=")
                    .append(dest);
            if (stops.size() > 2) {
                String wp = stops.subList(1, stops.size() - 1).stream()
                        .map(Stop::coordString)
                        .collect(Collectors.joining("|"));
                url.append("&waypoints=").append(encodeParam(wp));
            }
            url.append("&travelmode=").append(googleTravelMode());
            return url.toString();
        }
        if (stops != null && stops.size() == 1) {
            return stops.get(0).googleMapsPlaceUrl();
        }
        if (timelineItems != null && timelineItems.size() >= 2) {
            String origin = encodeParam(timelineItems.get(0).queryText());
            String dest = encodeParam(timelineItems.get(timelineItems.size() - 1).queryText());
            StringBuilder url = new StringBuilder("https://www.google.com/maps/dir/?api=1&origin=")
                    .append(origin)
                    .append("&destination=")
                    .append(dest);
            if (timelineItems.size() > 2) {
                String wp = timelineItems.subList(1, timelineItems.size() - 1).stream()
                        .map(TimelineItem::queryText)
                        .collect(Collectors.joining("|"));
                url.append("&waypoints=").append(encodeParam(wp));
            }
            url.append("&travelmode=").append(googleTravelMode());
            return url.toString();
        }
        if (timelineItems != null && timelineItems.size() == 1) {
            return timelineItems.get(0).googleMapsPlaceUrl();
        }
        return "https://www.google.com/maps/search/?api=1&query=" + encodeParam(destination);
    }

    public record DayTab(
            Long dayId,
            int dayNumber,
            LocalDate date,
            int stopCount,
            int totalActivities) {
    }

    public record Stop(
            int order,
            int sequence,
            String name,
            String address,
            double latitude,
            double longitude,
            LocalTime startTime,
            LocalTime endTime) {
        public String coordString() {
            return latitude + "," + longitude;
        }

        public String queryText() {
            return address == null || address.isBlank() ? name : name + ", " + address;
        }

        public String googleMapsPlaceUrl() {
            return "https://www.google.com/maps/search/?api=1&query=" + encodeParam(queryText());
        }
    }

    public record Leg(
            int index,
            Stop from,
            Stop to,
            int distanceMeters,
            int durationMinutes,
            String encodedPolyline,
            boolean straightLine,
            String warning) {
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

        public String googleMapsDirUrl() {
            return "https://www.google.com/maps/dir/?api=1&origin="
                    + encodeParam(from.coordString())
                    + "&destination="
                    + encodeParam(to.coordString());
        }
    }

    /**
     * Represents every activity in the day in its exact itinerary sequence (1..N),
     * whether pinned on the map or not,
     * so the route detail sidebar always matches the outer itinerary page 1-to-1.
     */
    public record TimelineItem(
            int sequence,
            Integer stopIndex,
            String name,
            String address,
            boolean hasCoords,
            LocalTime startTime,
            LocalTime endTime,
            Leg outgoingLeg) {
        public String queryText() {
            return address == null || address.isBlank() ? name : name + ", " + address;
        }

        public String googleMapsPlaceUrl() {
            return "https://www.google.com/maps/search/?api=1&query=" + encodeParam(queryText());
        }
    }
}
