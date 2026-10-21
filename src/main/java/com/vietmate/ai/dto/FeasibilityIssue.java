package com.vietmate.ai.dto;

/**
 * One problem found by the feasibility check.
 *
 * @param day           day number (1-based), 0 for the whole itinerary
 * @param activityIndex position inside the day (0-based), -1 for the whole day or itinerary
 */
public record FeasibilityIssue(Type type, Severity severity, int day, int activityIndex, String message) {

    public enum Severity { ERROR, WARNING }

    public enum Type {
        /** Two activities overlap in time. */
        OVERLAP,
        /** Not enough time to travel to the next place. */
        TRAVEL_TIME,
        /** The place is closed at the planned time. */
        OPENING_HOURS,
        /** The place was not found on Google Maps. */
        PLACE_NOT_FOUND,
        /** Google Maps marks the place as closed. */
        PLACE_CLOSED,
        /** The total cost is higher than the budget. */
        BUDGET,
        /** More activities in a day than the chosen pace allows. */
        TOO_MANY_ACTIVITIES,
        /** Fewer than two meals in a day. */
        MISSING_MEAL,
        /** The real-data check could not run (Maps not configured or unavailable). */
        CHECK_SKIPPED
    }
}
