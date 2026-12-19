package com.vietmate.ai.dto;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;

/**
 * Side-by-side comparison of existing activities vs AI-proposed activities for a day/session or full trip (UC042, SCR-15).
 */
public record RegeneratePreview(
        Long tripId,
        int dayNumber,
        RegenerateScope scope,
        String note,
        List<ExistingItem> existingInScope,
        List<AiItineraryPlan.PlanActivity> proposedActivities,
        String serializedProposalJson,
        List<DayComparison> dayComparisons
) {

    public RegeneratePreview(
            Long tripId,
            int dayNumber,
            RegenerateScope scope,
            String note,
            List<ExistingItem> existingInScope,
            List<AiItineraryPlan.PlanActivity> proposedActivities,
            String serializedProposalJson) {
        this(tripId, dayNumber, scope, note, existingInScope, proposedActivities, serializedProposalJson, List.of());
    }

    public RegeneratePreview {
        existingInScope = existingInScope == null ? List.of() : List.copyOf(existingInScope);
        proposedActivities = proposedActivities == null ? List.of() : List.copyOf(proposedActivities);
        dayComparisons = dayComparisons == null ? List.of() : List.copyOf(dayComparisons);
    }

    public boolean isFullTrip() {
        return scope == RegenerateScope.ALL_TRIP;
    }

    public List<ExistingItem> oldActivities() {
        return existingInScope;
    }

    public List<AiItineraryPlan.PlanActivity> newActivities() {
        return proposedActivities;
    }

    public String planJson() {
        return serializedProposalJson;
    }

    public String theme() {
        return scope != null ? scope.label() : null;
    }

    public record ExistingItem(
            Long id,
            int sequence,
            String placeName,
            String address,
            LocalTime startTime,
            LocalTime endTime,
            BigDecimal estimatedCost,
            boolean locked
    ) { }

    public record DayComparison(
            int dayNumber,
            String theme,
            List<ExistingItem> oldActivities,
            List<AiItineraryPlan.PlanActivity> newActivities
    ) { }
}
