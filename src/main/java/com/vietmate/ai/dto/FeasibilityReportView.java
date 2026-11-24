package com.vietmate.ai.dto;

import com.vietmate.itinerary.entity.FeasibilityTriggerType;

import java.time.LocalDateTime;
import java.util.List;

/**
 * View model of the latest feasibility check and AI fix suggestions for an itinerary (UC043, UC044, UC045, GBR-01).
 */
public record FeasibilityReportView(
        Long checkId,
        Long tripId,
        int score,
        int errorCount,
        int warningCount,
        boolean checkedWithMaps,
        LocalDateTime checkedAt,
        String summaryMessage,
        List<FeasibilityIssue> issues,
        List<FixSuggestion> fixSuggestions,
        FeasibilityTriggerType triggerType
) {

    public FeasibilityReportView(
            Long checkId,
            Long tripId,
            int score,
            int errorCount,
            int warningCount,
            boolean checkedWithMaps,
            LocalDateTime checkedAt,
            String summaryMessage,
            List<FeasibilityIssue> issues,
            List<FixSuggestion> fixSuggestions) {
        this(checkId, tripId, score, errorCount, warningCount, checkedWithMaps, checkedAt,
                summaryMessage, issues, fixSuggestions, FeasibilityTriggerType.RECHECK);
    }

    public FeasibilityReportView {
        issues = issues == null ? List.of() : List.copyOf(issues);
        fixSuggestions = fixSuggestions == null ? List.of() : List.copyOf(fixSuggestions);
    }

    /**
     * Only display the feasibility warning panel once the user has manually modified the itinerary
     * (MANUAL_EDIT) or explicitly interacted with feasibility check / fix tools (RECHECK, SUGGESTION, APPLY_FIX).
     * Freshly AI-generated itineraries (AI_GENERATE, AI_REGENERATE) hide the warning box initially.
     */
    public boolean showPanel() {
        return triggerType == null
                || (triggerType != FeasibilityTriggerType.AI_GENERATE
                    && triggerType != FeasibilityTriggerType.AI_REGENERATE);
    }

    public boolean feasible() {
        return errorCount == 0 && warningCount == 0;
    }

    public boolean hasErrors() {
        return errorCount > 0;
    }

    public boolean hasIssues() {
        return !issues.isEmpty();
    }

    public String statusLabel() {
        if (score >= 80 && errorCount == 0) {
            return "Khả thi tốt";
        }
        if (score >= 50) {
            return "Cần lưu ý";
        }
        return "Có xung đột";
    }

    public List<FeasibilityIssue> issuesForActivity(Long activityId) {
        if (activityId == null) {
            return List.of();
        }
        return issues.stream()
                .filter(i -> activityId.equals(i.activityId()))
                .toList();
    }

    public List<FixSuggestion> suggestionsForActivity(Long activityId) {
        if (activityId == null) {
            return List.of();
        }
        return fixSuggestions.stream()
                .filter(s -> activityId.equals(s.activityId()))
                .toList();
    }
}
