package com.vietmate.place.dto;

import java.time.DayOfWeek;
import java.time.LocalTime;

/**
 * One opening period of a place, as returned by Places API (New).
 * A period that closes after midnight has {@code closeDay} on the next day;
 * {@code closeDay == null} means the place stays open (24 hours).
 */
public record OpeningPeriod(DayOfWeek openDay, LocalTime openTime, DayOfWeek closeDay, LocalTime closeTime) {

    /** True when the whole interval [from, to] on {@code day} lies inside this period. */
    public boolean covers(DayOfWeek day, LocalTime from, LocalTime to) {
        if (closeDay == null) {
            return true;
        }
        if (openDay != day) {
            // A period that started the day before and closes after midnight still counts.
            return closeDay == day && openDay == day.minus(1) && !to.isAfter(closeTime);
        }
        if (from.isBefore(openTime)) {
            return false;
        }
        if (closeDay == day) {
            return !to.isAfter(closeTime);
        }
        return true; // closes on a later day
    }
}
