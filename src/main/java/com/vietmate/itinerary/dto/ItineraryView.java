package com.vietmate.itinerary.dto;

import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.itinerary.entity.TripTravelStyle;
import com.vietmate.itinerary.entity.VehicleType;

import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Everything the itinerary page shows (UC12, UC13); built inside the
 * transaction because open-in-view is off.
 */
public record ItineraryView(Long id, String title, String description, String destination, LocalDate startDate,
        LocalDate endDate,
        BigDecimal budget, int partySize, TripTravelStyle travelStyle, String interests,
        TripStatus status, boolean published, boolean canEdit, BigDecimal totalCost,
        List<Day> days, int dayCount, int nightCount, BigDecimal budgetMin, BigDecimal budgetMax) {

    /**
     * Older callers without the number of days / nights and the budget range
     * (UC027): taken from the days and the total.
     */
    public ItineraryView(Long id, String title, String description, String destination, LocalDate startDate,
            LocalDate endDate,
            BigDecimal budget, int partySize, TripTravelStyle travelStyle, String interests,
            TripStatus status, boolean published, boolean canEdit, BigDecimal totalCost, List<Day> days) {
        this(id, title, description, destination, startDate, endDate, budget, partySize, travelStyle, interests, status,
                published, canEdit, totalCost, days, Math.max(1, days == null ? 1 : days.size()),
                Math.max(0, (days == null ? 1 : days.size()) - 1), null, null);
    }

    /**
     * The travel dates are fixed (UC046); otherwise the days are shown as "Ngày 1,
     * Ngày 2 …".
     */
    public boolean hasDates() {
        return startDate != null && endDate != null;
    }

    /** e.g. "3 ngày 2 đêm". */
    public String durationLabel() {
        return dayCount + " ngày " + nightCount + " đêm";
    }

    /**
     * Upper value of the budget range per person, or the group total divided by the
     * party size.
     */
    public BigDecimal perPersonMax() {
        if (budgetMax != null) {
            return budgetMax;
        }
        return budget == null ? null
                : budget.divide(BigDecimal.valueOf(Math.max(1, partySize)), 0, java.math.RoundingMode.HALF_UP);
    }

    private static String encodeParam(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    public record Day(Long id, int dayNumber, LocalDate date, String note, BigDecimal totalCost,
            List<Item> activities) {

        /**
         * Multi-stop Google Maps URL for the whole day (or single-place search when < 2
         * stops).
         */
        public String googleMapsRouteUrl(String fallbackDestination) {
            if (activities == null || activities.isEmpty()) {
                return "https://www.google.com/maps/search/?api=1&query=" + encodeParam(fallbackDestination);
            }
            if (activities.size() == 1) {
                return activities.get(0).googleMapsPlaceUrl();
            }
            String origin = encodeParam(activities.get(0).routePoint());
            String destination = encodeParam(activities.get(activities.size() - 1).routePoint());
            StringBuilder url = new StringBuilder("https://www.google.com/maps/dir/?api=1&origin=")
                    .append(origin)
                    .append("&destination=")
                    .append(destination);
            if (activities.size() > 2) {
                String waypoints = activities.subList(1, activities.size() - 1).stream()
                        .map(Item::routePoint)
                        .collect(Collectors.joining("|"));
                url.append("&waypoints=").append(encodeParam(waypoints));
            }
            return url.toString();
        }
    }

    public record Item(Long id, int sequence, String placeId, String placeName, String address, BigDecimal latitude,
            BigDecimal longitude,
            LocalTime startTime, LocalTime endTime,
            BigDecimal estimatedCost, String details, String reason, boolean locked, boolean custom,
            TransportInfo transport) {

        public Item(Long id, int sequence, String placeName, String address, BigDecimal latitude,
                BigDecimal longitude,
                LocalTime startTime, LocalTime endTime,
                BigDecimal estimatedCost, String details, String reason, boolean locked, boolean custom,
                TransportInfo transport) {
            this(id, sequence, null, placeName, address, latitude, longitude, startTime, endTime, estimatedCost,
                    details, reason, locked, custom, transport);
        }

        public Item(Long id, int sequence, String placeName, String address, LocalTime startTime, LocalTime endTime,
                BigDecimal estimatedCost, String details, String reason, boolean locked, boolean custom,
                TransportInfo transport) {
            this(id, sequence, null, placeName, address, null, null, startTime, endTime, estimatedCost, details, reason,
                    locked, custom, transport);
        }

        public boolean isPendingChoice() {
            return com.vietmate.ai.service.FixedSlotScheduleHelper.isPendingChoice(placeId, placeName);
        }

        public String slotKind() {
            return com.vietmate.ai.service.FixedSlotScheduleHelper.slotKindOf(
                    placeId, placeName, details, reason, startTime);
        }

        public boolean isMealOrLodgingSlot() {
            return slotKind() != null;
        }

        public boolean isLodgingSlot() {
            return "LODGING".equals(slotKind());
        }

        public boolean hasCoordinates() {
            return latitude != null && longitude != null;
        }

        /**
         * Text for a Google Maps link: the address tells places with the same name
         * apart.
         */
        public String mapQuery() {
            return address == null || address.isBlank() ? placeName : placeName + ", " + address;
        }

        /**
         * Coordinate pair when available, otherwise place name + address for directions
         * waypoints.
         */
        public String routePoint() {
            if (hasCoordinates()) {
                return latitude.stripTrailingZeros().toPlainString() + ","
                        + longitude.stripTrailingZeros().toPlainString();
            }
            return mapQuery();
        }

        /** Direct Google Maps URL to open this place in a new tab or mobile app. */
        public String googleMapsPlaceUrl() {
            String q = (placeName != null && !placeName.isBlank()) ? mapQuery() : routePoint();
            return "https://www.google.com/maps/search/?api=1&query=" + encodeParam(q);
        }

        /** Minutes from the previous activity's endTime to this activity's startTime (>= 0), or null when unavailable. */
        public Long scheduledGapMinutesFrom(Item prev) {
            if (prev == null || prev.endTime == null || this.startTime == null) {
                return null;
            }
            long mins = java.time.Duration.between(prev.endTime, this.startTime).toMinutes();
            return mins >= 0 ? mins : null;
        }
    }

    public record TransportInfo(VehicleType vehicleType, LocalDateTime departureTime, LocalDateTime arrivalTime,
            String note, boolean hasPhoto, boolean hasReceipt) {
    }
}
