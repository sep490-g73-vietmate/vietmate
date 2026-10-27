package com.vietmate.itinerary.service;

import com.vietmate.itinerary.entity.Activity;

import java.time.Duration;
import java.time.LocalTime;
import java.util.List;

/**
 * GBR-20: after activities are reordered, each one keeps its duration and the activities of the day follow the
 * new order without overlap; locked activities keep their time. Activities without both times are left alone.
 */
public final class ActivityTimes {

    private ActivityTimes() {
    }

    /**
     * @param ordered activities of one day in their new order
     * @param dayStart the earliest start time of the day before the move, or null to keep the first timed activity
     */
    public static void reflow(List<Activity> ordered, LocalTime dayStart) {
        LocalTime cursor = dayStart;
        for (Activity a : ordered) {
            if (a.getStartTime() == null || a.getEndTime() == null) {
                continue;
            }
            if (a.isLocked()) {
                cursor = later(cursor, a.getEndTime());
                continue;
            }
            Duration length = Duration.between(a.getStartTime(), a.getEndTime());
            LocalTime start = cursor == null ? a.getStartTime() : cursor;
            LocalTime end = start.plus(length);
            if (end.isBefore(start)) {
                // would run past midnight: keep the original times and let the feasibility check (UC16) report it
                cursor = a.getEndTime();
                continue;
            }
            a.setStartTime(start);
            a.setEndTime(end);
            cursor = end;
        }
    }

    /** Earliest start time among the activities, or null when none has a time. */
    public static LocalTime earliestStart(List<Activity> activities) {
        LocalTime min = null;
        for (Activity a : activities) {
            if (a.getStartTime() != null && a.getEndTime() != null && (min == null || a.getStartTime().isBefore(min))) {
                min = a.getStartTime();
            }
        }
        return min;
    }

    private static LocalTime later(LocalTime a, LocalTime b) {
        return a == null || b.isAfter(a) ? b : a;
    }
}
