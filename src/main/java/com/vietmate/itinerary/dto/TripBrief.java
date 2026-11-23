package com.vietmate.itinerary.dto;

import com.vietmate.itinerary.entity.TripStatus;

import java.time.LocalDate;

/**
 * The basic facts of a trip that other modules need (member: invitations, publish page).
 * The dates are null until they are fixed (UC027, UC046); dayCount / nightCount are always set.
 */
public record TripBrief(Long id, Long ownerId, String title, String destination, LocalDate startDate, LocalDate endDate,
                        TripStatus status, boolean published, int partySize, int dayCount, int nightCount) {

    /** Older callers: the number of days follows the dates. */
    public TripBrief(Long id, Long ownerId, String title, String destination, LocalDate startDate, LocalDate endDate,
                     TripStatus status, boolean published, int partySize) {
        this(id, ownerId, title, destination, startDate, endDate, status, published, partySize,
                startDate == null || endDate == null ? 1 : (int) (endDate.toEpochDay() - startDate.toEpochDay() + 1),
                startDate == null || endDate == null ? 0 : (int) (endDate.toEpochDay() - startDate.toEpochDay()));
    }

    public boolean hasDates() {
        return startDate != null && endDate != null;
    }

    /** e.g. "3 ngày 2 đêm". */
    public String durationLabel() {
        return dayCount + " ngày " + nightCount + " đêm";
    }

    /** The trip has started (or ended): it can no longer take new members. A trip without dates has not started. */
    public boolean started(LocalDate today) {
        return status == TripStatus.COMPLETED || status == TripStatus.ONGOING
                || (startDate != null && !startDate.isAfter(today));
    }
}
