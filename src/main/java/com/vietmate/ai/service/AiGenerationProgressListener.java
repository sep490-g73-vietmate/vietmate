package com.vietmate.ai.service;

import java.util.List;
import java.util.Map;

/**
 * Callback interface for reporting real-time progress during AI itinerary generation (SSE streaming).
 */
public interface AiGenerationProgressListener {

    AiGenerationProgressListener NOOP = new AiGenerationProgressListener() {
        @Override
        public void onStage(int step, int totalSteps, String message) {
        }

        @Override
        public void onDayReady(int dayNumber, String theme, List<Map<String, Object>> activities) {
        }
    };

    void onStage(int step, int totalSteps, String message);

    void onDayReady(int dayNumber, String theme, List<Map<String, Object>> activities);

    /** DEF-89: the user cancelled the request; the AI client stops reading the answer and sends no further request. */
    default boolean isCancelled() {
        return false;
    }

    /** UC041 alternative flow: the AI did not answer and the fallback planner built the itinerary (0 coins, BR-36). */
    default void onFallbackPlanner() {
    }
}
