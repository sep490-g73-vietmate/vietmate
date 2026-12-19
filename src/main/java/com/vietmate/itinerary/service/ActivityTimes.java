package com.vietmate.itinerary.service;

import com.vietmate.itinerary.entity.Activity;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * BR-20: after activities are reordered (UC035), each one keeps its duration and starts after the activity
 * before it has ended plus the time to travel there, so the new order passes the travel-time check of BR-01.
 * Locked activities (UC036) and meal / overnight cards keep their time; a moved activity never overlaps them
 * (it is placed after them instead). Activities without both times are left alone.
 */
public final class ActivityTimes {

    /** Travel time used when one of the two places has no coordinates. */
    static final int DEFAULT_TRAVEL_MINUTES = 15;
    /** Average door-to-door speed in town, km/h, for the travel estimate. */
    static final double TOWN_SPEED_KMH = 25.0;

    private ActivityTimes() {
    }

    /**
     * @param ordered activities of one day in their new order (their sequence is renumbered by start time)
     * @param dayStart the earliest start time of the day before the move, or null to keep the first timed activity
     */
    public static void reflow(List<Activity> ordered, LocalTime dayStart) {
        List<Activity> anchors = new ArrayList<>();
        for (Activity a : ordered) {
            if (isAnchor(a) && a.getStartTime() != null && a.getEndTime() != null) {
                anchors.add(a);
            }
        }
        LocalTime cursor = dayStart;
        Activity prev = null;
        for (Activity a : ordered) {
            if (a.getStartTime() == null || a.getEndTime() == null) {
                continue;
            }
            if (anchors.contains(a)) {
                cursor = later(cursor, a.getEndTime());
                prev = a;
                continue;
            }
            Duration length = Duration.between(a.getStartTime(), a.getEndTime());
            LocalTime start = cursor == null ? a.getStartTime()
                    : (prev == null ? cursor : cursor.plusMinutes(travelMinutes(prev, a)));
            // never overlap a locked activity or a meal / overnight card: go after it
            boolean moved = true;
            while (moved) {
                moved = false;
                LocalTime end = start.plus(length);
                for (Activity b : anchors) {
                    if (start.isBefore(b.getEndTime()) && end.isAfter(b.getStartTime()) && !end.isBefore(start)) {
                        start = b.getEndTime().plusMinutes(travelMinutes(b, a));
                        moved = true;
                    }
                }
            }
            LocalTime end = start.plus(length);
            if (end.isBefore(start) || start.isBefore(cursor == null ? LocalTime.MIN : cursor)) {
                // would run past midnight: keep the original times and let the feasibility check report it
                cursor = later(cursor, a.getEndTime());
                prev = a;
                continue;
            }
            a.setStartTime(start);
            a.setEndTime(end);
            cursor = end;
            prev = a;
        }
        List<Activity> byTime = new ArrayList<>(ordered);
        byTime.sort(Comparator.comparing((Activity a) -> a.getStartTime() == null ? LocalTime.MAX : a.getStartTime()));
        short seq = 1;
        for (Activity a : byTime) {
            a.setSequence(seq++);
        }
    }

    /** Keeps its time when others move: locked (UC036) or a meal / overnight card (fixed time window). */
    static boolean isAnchor(Activity a) {
        return a.isLocked() || (a.getActivityType() != null && a.getActivityType().isSlot());
    }

    /** Estimated minutes from one place to the next: straight-line distance at town speed, 5 – 120 minutes. */
    static int travelMinutes(Activity from, Activity to) {
        if (from.getLatitude() == null || from.getLongitude() == null || to.getLatitude() == null || to.getLongitude() == null) {
            return DEFAULT_TRAVEL_MINUTES;
        }
        double km = haversineKm(from.getLatitude(), from.getLongitude(), to.getLatitude(), to.getLongitude());
        int minutes = (int) Math.ceil(km * 1.3 / TOWN_SPEED_KMH * 60);   // roads are about 1.3 × the straight line
        return Math.max(5, Math.min(120, minutes));
    }

    private static double haversineKm(BigDecimal lat1, BigDecimal lng1, BigDecimal lat2, BigDecimal lng2) {
        double p1 = Math.toRadians(lat1.doubleValue());
        double p2 = Math.toRadians(lat2.doubleValue());
        double dp = p2 - p1;
        double dl = Math.toRadians(lng2.doubleValue() - lng1.doubleValue());
        double h = Math.sin(dp / 2) * Math.sin(dp / 2) + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) * Math.sin(dl / 2);
        return 6371.0 * 2 * Math.atan2(Math.sqrt(h), Math.sqrt(1 - h));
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
