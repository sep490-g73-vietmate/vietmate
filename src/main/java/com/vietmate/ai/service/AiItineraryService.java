package com.vietmate.ai.service;

import com.vietmate.ai.dto.AiItineraryResult;
import com.vietmate.ai.dto.ItineraryRequest;

/** Create an itinerary with AI (FE-02) and check its feasibility (FE-03). Nothing is saved here. */
public interface AiItineraryService {

    /**
     * Asks Gemini for an itinerary, parses it and runs the feasibility check.
     *
     * @throws com.vietmate.ai.client.AiClientException when Gemini cannot be reached
     * @throws InvalidAiOutputException                 when even the corrected answer is not a valid itinerary
     */
    AiItineraryResult generate(ItineraryRequest request);
}
