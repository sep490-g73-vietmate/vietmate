package com.vietmate.ai.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * Structured JSON itinerary returned by the fine-tuned AI model (API-01, {@code itinerary_schema.json}).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AiItineraryPlan(
        String title,
        String summary,
        List<PlanDay> days,
        @JsonProperty("total_estimated_cost") Long totalEstimatedCost,
        @JsonFormat(with = JsonFormat.Feature.ACCEPT_SINGLE_VALUE_AS_ARRAY) List<String> notes
) {

    public AiItineraryPlan {
        days = days == null ? List.of() : List.copyOf(days);
        notes = notes == null ? List.of() : List.copyOf(notes);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PlanDay(
            Integer day,
            String theme,
            List<PlanActivity> activities
    ) {
        public PlanDay {
            activities = activities == null ? List.of() : List.copyOf(activities);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PlanActivity(
            String session,
            @JsonProperty("start_time") String startTime,
            @JsonProperty("end_time") String endTime,
            @JsonProperty("place_id") String placeId,
            @JsonProperty("place_name") String placeName,
            @JsonProperty("estimated_cost") Long estimatedCost,
            String reason,
            String address,
            @JsonProperty("place_type") String placeType,
            Double latitude,
            Double longitude
    ) {
        public PlanActivity(String session, String startTime, String endTime,
                            String placeId, String placeName, Long estimatedCost, String reason) {
            this(session, startTime, endTime, placeId, placeName, estimatedCost, reason, null, null, null, null);
        }

        public boolean locked() {
            return false;
        }
    }
}
