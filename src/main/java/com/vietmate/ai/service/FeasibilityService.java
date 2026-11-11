package com.vietmate.ai.service;

import com.vietmate.ai.dto.FeasibilityReportView;
import com.vietmate.ai.dto.FeasibilityResult;
import com.vietmate.itinerary.entity.Trip;
import com.vietmate.itinerary.entity.FeasibilityTriggerType;

import java.util.Optional;

/**
 * Checks itinerary feasibility against map data and business rules (UC043, GBR-01).
 */
public interface FeasibilityService {

    /**
     * Runs a feasibility check for the trip, saves the result in {@code feasibility_checks} and {@code trips},
     * and returns the report view.
     */
    FeasibilityReportView check(Long tripId, Long userId, FeasibilityTriggerType triggerType);

    /**
     * Runs the GBR-01 rules ({@link FeasibilityRules}) on a trip, saved or still a draft, with the map data, and
     * saves nothing. For the AI flow (UC041, UC042, UC044) to test a plan before saving it, and for the model
     * evaluation (W10 2.5). {@link FeasibilityResult#passes()} is false while the plan has an ERROR.
     */
    FeasibilityResult evaluate(Trip trip);

    /**
     * Loads the latest feasibility report of the trip (running an initial check if none exists yet and the trip has activities).
     */
    Optional<FeasibilityReportView> latestOrCheck(Long tripId, Long userId);

    /**
     * Returns true when the latest feasibility check of the trip has at least one ERROR-level issue (GBR-04).
     */
    boolean hasBlockingErrors(Long tripId);
}

