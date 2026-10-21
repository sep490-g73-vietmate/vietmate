package com.vietmate.ai.dto;

import java.util.List;

/**
 * Result of the feasibility check of one itinerary.
 *
 * @param score         0 – 100: 100 minus 15 per error and 5 per warning
 * @param realDataUsed  true when Google Maps data (places, opening hours, routes) was used
 */
public record FeasibilityReport(int score, boolean realDataUsed, List<FeasibilityIssue> issues) {

    public FeasibilityReport {
        issues = issues == null ? List.of() : List.copyOf(issues);
    }

    public long errors() {
        return issues.stream().filter(i -> i.severity() == FeasibilityIssue.Severity.ERROR).count();
    }

    public long warnings() {
        return issues.stream().filter(i -> i.severity() == FeasibilityIssue.Severity.WARNING).count();
    }

    /** Feasible means no error; warnings are shown to the user but do not block saving. */
    public boolean feasible() {
        return errors() == 0;
    }
}
