package com.vietmate.ai.dto;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;

/**
 * Side-by-side comparison of existing activities vs AI-proposed activities for a day/session (UC042 Step 6, SCR-15).
 */
public record RegeneratePreview(
        Long tripId,
        int dayNumber,
        RegenerateScope scope,
        String note,
        List<ExistingItem> existingInScope,
        List<AiItineraryPlan.PlanActivity> proposedActivities,
        String serializedProposalJson
) {

    public RegeneratePreview {
        existingInScope = existingInScope == null ? List.of() : List.copyOf(existingInScope);
        proposedActivities = proposedActivities == null ? List.of() : List.copyOf(proposedActivities);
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
}
