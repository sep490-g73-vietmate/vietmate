package com.vietmate.ai.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * One feasibility error or warning found on an itinerary (UC043, GBR-01).
 *
 * @param level      "ERROR" (-15 pts) or "WARNING" (-5 pts)
 * @param rule       TIME_OVERLAP, TRAVEL_TIME, OPENING_HOURS, PLACE_CLOSED, OVER_BUDGET,
 *                   CUSTOM_PLACE, PACE_DENSITY, MISSING_MEALS, MAPS_UNAVAILABLE
 * @param dayNumber  1-based day number (null for trip-level rules such as OVER_BUDGET)
 * @param activityId activity ID (null for day/trip-level rules)
 * @param placeName  activity place name when applicable
 * @param message    Vietnamese explanation shown to the user
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record FeasibilityIssue(
        String level,
        String rule,
        Integer dayNumber,
        Long activityId,
        String placeName,
        String message
) {

    public String code() {
        return rule;
    }

    public String detail() {
        return null;
    }

    public boolean isError() {
        return "ERROR".equalsIgnoreCase(level);
    }

    public boolean isWarning() {
        return "WARNING".equalsIgnoreCase(level);
    }
}
