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
                            List<Day> days) {

    public record Day(Long id, int dayNumber, LocalDate date, String note, List<Item> activities) {
    }

    public record Item(Long id, int sequence, String placeName, String address, LocalTime startTime, LocalTime endTime,
                       BigDecimal estimatedCost, String details, String reason, boolean locked, boolean custom,
                       TransportInfo transport, BigDecimal latitude, BigDecimal longitude) {

        public Item(Long id, int sequence, String placeName, String address, LocalTime startTime, LocalTime endTime,
                    BigDecimal estimatedCost, String details, String reason, boolean locked, boolean custom,
                    TransportInfo transport) {
            this(id, sequence, placeName, address, startTime, endTime, estimatedCost, details, reason, locked, custom,
                    transport, null, null);
        }

        public boolean hasCoordinates() {
            return latitude != null && longitude != null;
        }
    }

    public record TransportInfo(VehicleType vehicleType, LocalDateTime departureTime, LocalDateTime arrivalTime,
                                String note, boolean hasPhoto, boolean hasReceipt) {
    }
}
