package com.vietmate.itinerary.dto;

import com.vietmate.itinerary.entity.TripStatus;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

/** A row of the list of the user's itineraries and trips (UC12). The budget is the group total. */
public record ItinerarySummary(Long id, String title, String destination, LocalDate startDate, LocalDate endDate,
                               BigDecimal budget, TripStatus status, boolean published, boolean owner, int partySize) {

    public ItinerarySummary(Long id, String title, String destination, LocalDate startDate, LocalDate endDate,
                            BigDecimal budget, TripStatus status, boolean published, boolean owner) {
        this(id, title, destination, startDate, endDate, budget, status, published, owner, 1);
    }

    public long dayCount() {
        return endDate.toEpochDay() - startDate.toEpochDay() + 1;
    }

    /** Budget of one person, the amount the pages show first; null when no budget is set. */
    public BigDecimal perPerson() {
        return budget == null ? null : budget.divide(BigDecimal.valueOf(Math.max(1, partySize)), 0, RoundingMode.HALF_UP);
    }
}
