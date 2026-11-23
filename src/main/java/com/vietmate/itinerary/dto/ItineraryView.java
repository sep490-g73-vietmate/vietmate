package com.vietmate.itinerary.dto;

import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.itinerary.entity.TripTravelStyle;
import com.vietmate.itinerary.entity.VehicleType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/** Everything the itinerary page shows (UC12, UC13); built inside the transaction because open-in-view is off. */
public record ItineraryView(Long id, String title, String description, String destination, LocalDate startDate, LocalDate endDate,
                            BigDecimal budget, int partySize, TripTravelStyle travelStyle, String interests,
                            TripStatus status, boolean published, boolean canEdit, BigDecimal totalCost,
                            List<Day> days, int dayCount, int nightCount, BigDecimal budgetMin, BigDecimal budgetMax) {

    /** Older callers without the number of days / nights and the budget range (UC027): taken from the days and the total. */
    public ItineraryView(Long id, String title, String description, String destination, LocalDate startDate, LocalDate endDate,
                         BigDecimal budget, int partySize, TripTravelStyle travelStyle, String interests,
                         TripStatus status, boolean published, boolean canEdit, BigDecimal totalCost, List<Day> days) {
        this(id, title, description, destination, startDate, endDate, budget, partySize, travelStyle, interests, status,
                published, canEdit, totalCost, days, Math.max(1, days == null ? 1 : days.size()),
                Math.max(0, (days == null ? 1 : days.size()) - 1), null, null);
    }

    /** The travel dates are fixed (UC046); otherwise the days are shown as "Ngày 1, Ngày 2 …". */
    public boolean hasDates() {
        return startDate != null && endDate != null;
    }

    /** e.g. "3 ngày 2 đêm". */
    public String durationLabel() {
        return dayCount + " ngày " + nightCount + " đêm";
    }

    /** Upper value of the budget range per person, or the group total divided by the party size. */
    public BigDecimal perPersonMax() {
        if (budgetMax != null) {
            return budgetMax;
        }
        return budget == null ? null : budget.divide(BigDecimal.valueOf(Math.max(1, partySize)), 0, java.math.RoundingMode.HALF_UP);
    }

    public record Day(Long id, int dayNumber, LocalDate date, String note, BigDecimal totalCost, List<Item> activities) {
    }

    public record Item(Long id, int sequence, String placeName, String address, BigDecimal latitude, BigDecimal longitude,
                       LocalTime startTime, LocalTime endTime,
                       BigDecimal estimatedCost, String details, String reason, boolean locked, boolean custom,
                       TransportInfo transport) {

        public Item(Long id, int sequence, String placeName, String address, LocalTime startTime, LocalTime endTime,
                    BigDecimal estimatedCost, String details, String reason, boolean locked, boolean custom,
                    TransportInfo transport) {
            this(id, sequence, placeName, address, null, null, startTime, endTime, estimatedCost, details, reason,
                    locked, custom, transport);
        }

        public boolean hasCoordinates() {
            return latitude != null && longitude != null;
        }

        /** Text for a Google Maps link: the address tells places with the same name apart. */
        public String mapQuery() {
            return address == null ? placeName : placeName + ", " + address;
        }
    }

    public record TransportInfo(VehicleType vehicleType, LocalDateTime departureTime, LocalDateTime arrivalTime,
                                String note, boolean hasPhoto, boolean hasReceipt) {
    }
}
