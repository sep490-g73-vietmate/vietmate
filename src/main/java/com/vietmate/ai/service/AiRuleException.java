package com.vietmate.ai.service;

/**
 * Business rule violation in the AI itinerary & feasibility workflows (UC041 – UC045, GBR-01, GBR-04, GBR-19).
 */
public class AiRuleException extends RuntimeException {

    private final String code;

    public AiRuleException(String message) {
        this(null, message);
    }

    public AiRuleException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}

