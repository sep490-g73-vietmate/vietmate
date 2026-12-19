package com.vietmate.discovery.dto;

import java.util.List;

/**
 * Match score of a traveler for a trip (GBR-21).
 *
 * @param percent  0 – 100, or null when no criterion could be compared (no profile data or no trip criteria)
 * @param criteria every criterion with its result, in weight order
 */
public record MatchResult(Integer percent, List<Criterion> criteria) {

    public enum Outcome { MATCH, PARTIAL, MISS, SKIPPED }

    /**
     * @param key    budget, style, interests, age, gender
     * @param weight GBR-21 weight in percent (30, 25, 20, 15, 10)
     * @param detail short explanation for the user, e.g. "Ngân sách của bạn nằm trong khoảng của chuyến đi"
     */
    public record Criterion(String key, int weight, Outcome outcome, String detail) {
    }

    public boolean known() {
        return percent != null;
    }
}
