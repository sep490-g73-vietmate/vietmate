package com.vietmate.ai.dto;

/** Travel pace chosen by the user; limits the number of activities per day (meals not counted). */
public enum Pace {
    SLOW("chậm", 4), MEDIUM("vừa", 5), FAST("nhanh", 6);

    private final String label;
    private final int maxActivitiesPerDay;

    Pace(String label, int maxActivitiesPerDay) {
        this.label = label;
        this.maxActivitiesPerDay = maxActivitiesPerDay;
    }

    /** Vietnamese word used in the prompt. */
    public String label() {
        return label;
    }

    public int maxActivitiesPerDay() {
        return maxActivitiesPerDay;
    }

    /** Accepts SLOW / MEDIUM / FAST or the Vietnamese words used in the training sheets. */
    public static Pace parse(String value) {
        String v = value == null ? "" : value.trim().toLowerCase();
        return switch (v) {
            case "slow", "chậm", "cham" -> SLOW;
            case "fast", "nhanh" -> FAST;
            default -> MEDIUM;
        };
    }
}
