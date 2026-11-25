package com.vietmate.ai.dto;

import java.time.LocalTime;

/**
 * Scope for AI regeneration (UC042, SCR-15): full trip across all days, a single full day,
 * or a single session (MORNING / AFTERNOON / EVENING).
 */
public enum RegenerateScope {
    ALL_TRIP("Toàn bộ các ngày", LocalTime.of(0, 0), LocalTime.of(23, 59)),
    ALL_DAY("Cả ngày", LocalTime.of(0, 0), LocalTime.of(23, 59)),
    MORNING("Buổi sáng", LocalTime.of(5, 30), LocalTime.of(11, 30)),
    AFTERNOON("Buổi chiều", LocalTime.of(11, 0), LocalTime.of(18, 0)),
    EVENING("Buổi tối", LocalTime.of(17, 0), LocalTime.of(23, 59));

    private final String label;
    private final LocalTime start;
    private final LocalTime end;

    RegenerateScope(String label, LocalTime start, LocalTime end) {
        this.label = label;
        this.start = start;
        this.end = end;
    }

    public String label() {
        return label;
    }

    public LocalTime start() {
        return start;
    }

    public LocalTime end() {
        return end;
    }

    public boolean isFullTrip() {
        return this == ALL_TRIP;
    }

    /**
     * Checks whether an activity's start time belongs to this scope.
     */
    public boolean includes(LocalTime startTime) {
        if (this == ALL_TRIP || this == ALL_DAY) {
            return true;
        }
        if (startTime == null) {
            return this == MORNING;
        }
        return switch (this) {
            case MORNING -> !startTime.isAfter(LocalTime.of(11, 29));
            case AFTERNOON -> !startTime.isBefore(LocalTime.of(11, 30)) && !startTime.isAfter(LocalTime.of(17, 29));
            case EVENING -> !startTime.isBefore(LocalTime.of(17, 30));
            case ALL_DAY, ALL_TRIP -> true;
        };
    }

    public static RegenerateScope fromCode(String code) {
        if (code == null || code.isBlank()) {
            return ALL_DAY;
        }
        for (RegenerateScope s : values()) {
            if (s.name().equalsIgnoreCase(code.trim())) {
                return s;
            }
        }
        return ALL_DAY;
    }
}
