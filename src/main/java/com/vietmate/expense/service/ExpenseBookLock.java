package com.vietmate.expense.service;

import com.vietmate.itinerary.entity.Trip;
import com.vietmate.itinerary.entity.TripStatus;

import java.time.LocalDate;

/**
 * DR-24 with a final round (Bắc, 10/12/2026): the expense book of a COMPLETED trip stays open for
 * {@value #GRACE_DAYS} days after the last day of the trip, so the Trip Owner can fix the last expenses and close
 * the final split round (UC165) and members can still report a wrong expense (UC166). After that the expenses are
 * locked for good; recording and confirming payments (UC099, UC100) is always allowed.
 */
public final class ExpenseBookLock {

    /** Days after the end date during which a COMPLETED trip can still close its last round. */
    public static final int GRACE_DAYS = 7;

    private ExpenseBookLock() {
    }

    /** The expenses can no longer be added, changed, reported or closed. */
    public static boolean locked(Trip trip, LocalDate today) {
        if (trip.getStatus() != TripStatus.COMPLETED) {
            return false;
        }
        LocalDate until = finalCloseUntil(trip);
        return until == null || today.isAfter(until);
    }

    /** Last day of the final round for a COMPLETED trip, or {@code null} when the trip is not COMPLETED. */
    public static LocalDate finalCloseUntil(Trip trip) {
        if (trip.getStatus() != TripStatus.COMPLETED || trip.getEndDate() == null) {
            return null;
        }
        return trip.getEndDate().plusDays(GRACE_DAYS);
    }
}
