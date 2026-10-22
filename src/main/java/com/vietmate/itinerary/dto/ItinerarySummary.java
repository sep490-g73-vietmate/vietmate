package com.vietmate.itinerary.dto;

import com.vietmate.itinerary.entity.TripStatus;

import java.math.BigDecimal;
import java.time.LocalDate;

/** A row of the list of the user's itineraries and trips (UC12). */
public record ItinerarySummary(Long id, String title, String destination, LocalDate startDate, LocalDate endDate,
                               BigDecimal budget, TripStatus status, boolean published, boolean owner) {

    public long dayCount() {
        return endDate.toEpochDay() - startDate.toEpochDay() + 1;
    }
}
