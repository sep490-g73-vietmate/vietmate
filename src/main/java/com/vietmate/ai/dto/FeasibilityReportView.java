package com.vietmate.ai.dto;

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
        List<FixSuggestion> fixSuggestions
) {

    public FeasibilityReportView {
        issues = issues == null ? List.of() : List.copyOf(issues);
        fixSuggestions = fixSuggestions == null ? List.of() : List.copyOf(fixSuggestions);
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
