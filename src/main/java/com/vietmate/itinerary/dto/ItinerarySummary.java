package com.vietmate.itinerary.dto;

import com.vietmate.itinerary.entity.TripStatus;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

/**
 * A row of the list of the user's itineraries and trips (UC026). The budget is the group total; budgetMin / budgetMax
 * are the range per person (UC027). The dates are null until they are fixed (UC046).
 */
public record ItinerarySummary(Long id, String title, String destination, LocalDate startDate, LocalDate endDate,
                               BigDecimal budget, TripStatus status, boolean published, boolean owner, int partySize,
                               int days, int nights, BigDecimal budgetMin, BigDecimal budgetMax) {

    public ItinerarySummary(Long id, String title, String destination, LocalDate startDate, LocalDate endDate,
                            BigDecimal budget, TripStatus status, boolean published, boolean owner, int partySize) {
        this(id, title, destination, startDate, endDate, budget, status, published, owner, partySize,
                lengthOf(startDate, endDate), Math.max(0, lengthOf(startDate, endDate) - 1), null, null);
    }

    public ItinerarySummary(Long id, String title, String destination, LocalDate startDate, LocalDate endDate,
                            BigDecimal budget, TripStatus status, boolean published, boolean owner) {
        this(id, title, destination, startDate, endDate, budget, status, published, owner, 1);
    }

    private static int lengthOf(LocalDate start, LocalDate end) {
        return start == null || end == null ? 1 : (int) (end.toEpochDay() - start.toEpochDay() + 1);
    }

    public long dayCount() {
        return days;
    }

    public boolean hasDates() {
        return startDate != null && endDate != null;
    }

    /** e.g. "3 ngày 2 đêm". */
    public String durationLabel() {
        return days + " ngày " + nights + " đêm";
    }

    /** Upper budget of one person, the amount the pages show first; null when no budget is set. */
    public BigDecimal perPerson() {
        if (budgetMax != null) {
            return budgetMax;
        }
        return budget == null ? null : budget.divide(BigDecimal.valueOf(Math.max(1, partySize)), 0, RoundingMode.HALF_UP);
    }
}
