package com.vietmate.ai.dto;

import java.util.List;

/**
 * Result of the GBR-01 rules on one itinerary (UC043), before it is saved.
 *
 * @param issues          errors, warnings and MSG72 notes (level INFO, not counted in the score)
 * @param errorCount      ERROR issues (-15 each)
 * @param warningCount    WARNING issues (-5 each)
 * @param score           max(0, 100 - 15 x errors - 5 x warnings)
 * @param checkedWithMaps false when the map service did not answer for at least one activity (MSG72)
 */
public record FeasibilityResult(List<FeasibilityIssue> issues, int errorCount, int warningCount, int score,
                                boolean checkedWithMaps) {

    public FeasibilityResult {
        issues = issues == null ? List.of() : List.copyOf(issues);
    }

    /** No ERROR and no WARNING (MSG71). MSG72 notes alone do not make a plan infeasible. */
    public boolean feasible() {
        return errorCount == 0 && warningCount == 0;
    }

    /** GBR-04: an AI plan may be saved only without ERROR issues. */
    public boolean passes() {
        return errorCount == 0;
    }

    public List<FeasibilityIssue> issuesFor(Long activityId) {
        return activityId == null ? List.of() : issues.stream().filter(i -> activityId.equals(i.activityId())).toList();
    }
}
