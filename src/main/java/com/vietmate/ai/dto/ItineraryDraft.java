package com.vietmate.ai.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/**
 * Itinerary returned by Gemini (JSON format of SDD IV.1). It is only a draft: the feasibility
 * check runs on it before anything is shown or saved.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ItineraryDraft(String summary, Long totalEstimatedCost, List<DayPlan> days, List<String> notes) {

    public ItineraryDraft {
        days = days == null ? List.of() : List.copyOf(days);
        notes = notes == null ? List.of() : List.copyOf(notes);
    }

    /** Sum of the activity costs (more reliable than totalEstimatedCost written by the model). */
    public long sumOfCosts() {
        return days.stream().flatMap(d -> d.activities().stream())
                .mapToLong(a -> a.estimatedCost() == null ? 0 : a.estimatedCost()).sum();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DayPlan(int day, List<ActivityPlan> activities) {
        public DayPlan {
            activities = activities == null ? List.of() : List.copyOf(activities);
        }
    }

    /**
     * @param start  "HH:mm"
     * @param end    "HH:mm"
     * @param type   MEAL, SIGHTSEEING, ACTIVITY, SHOPPING, REST, ...
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ActivityPlan(String start, String end, String place, String type,
                               TravelLeg travelFromPrevious, Long estimatedCost, String reason) {

        public boolean meal() {
            return "MEAL".equalsIgnoreCase(type);
        }

        public boolean rest() {
            return "REST".equalsIgnoreCase(type);
        }
    }

    /** Travel from the previous activity, as estimated by the model. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record TravelLeg(Integer minutes, String mode) { }
}
