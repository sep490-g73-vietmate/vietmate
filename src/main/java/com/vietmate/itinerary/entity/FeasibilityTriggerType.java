package com.vietmate.itinerary.entity;

/**
 * What triggered a feasibility check (table feasibility_checks.trigger_type, GBR-01, UC043).
 */
public enum FeasibilityTriggerType {
    MANUAL_EDIT,
    AI_GENERATE,
    AI_REGENERATE,
    APPLY_FIX,
    SUGGESTION,
    RECHECK
}

