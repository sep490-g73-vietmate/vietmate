package com.vietmate.ai.service;

import com.vietmate.ai.dto.FixSuggestion;
import com.vietmate.ai.dto.PlaceChoiceOption;
import com.vietmate.ai.dto.RegenerateForm;
import com.vietmate.ai.dto.RegeneratePreview;
import com.vietmate.ai.dto.RegenerateScope;
import com.vietmate.itinerary.dto.ItineraryForm;

import java.util.List;

/**
 * AI itinerary generation, partial regeneration, fix suggestions and applying suggestions
 * (UC041, UC042, UC044, UC045, GBR-01, GBR-04, GBR-19).
 */
public interface AiItineraryService {

    /**
     * Generates a complete itinerary using the fine-tuned AI model and Qdrant + Places API candidates,
     * saves it as a DRAFT trip, runs feasibility check (UC043), and returns the new trip ID (UC041).
     */
    Long generateItinerary(Long userId, ItineraryForm form, String extraPrompt);

    /**
     * Streaming-aware overload that emits stage updates and completed days to {@code listener} while generating.
     */
    default Long generateItinerary(Long userId, ItineraryForm form, String extraPrompt,
                                   AiGenerationProgressListener listener) {
        return generateItinerary(userId, form, extraPrompt);
    }

    /**
     * Generates a side-by-side preview of AI-regenerated activities for one day or session while keeping
     * all locked activities intact (UC042 Steps 1-6).
     */
    RegeneratePreview previewRegenerate(Long tripId, Long userId, RegenerateForm form);

    /**
     * Applies the AI-regenerated activities to the unlocked slots of the chosen day/session and re-runs
     * the feasibility check (UC042 Steps 7-9).
     */
    void applyRegenerate(Long tripId, Long userId, int dayNumber, RegenerateScope scope, String proposalJson);

    /**
     * Generates 3-5 AI fix suggestions / nearby alternative places for a specific activity or for all
     * current feasibility issues of the trip (UC044, GBR-19).
     */
    List<FixSuggestion> generateFixSuggestions(Long tripId, Long userId, Long targetActivityId);

    /**
     * Applies one AI fix suggestion to the itinerary and re-runs the feasibility check (UC045, UC043).
     */
    void applyFixSuggestion(Long tripId, Long userId, String suggestionId);

    /**
     * Dismisses (discards) one AI fix suggestion without changing the itinerary (UC045).
     */
    void dismissFixSuggestion(Long tripId, Long userId, String suggestionId);

    /**
     * Lists candidate restaurants or hotels with comparison highlights and "Xem đặc điểm" reasons
     * for a meal or lodging activity slot (free, 0 AI coins).
     */
    default List<PlaceChoiceOption> listPlaceOptionsForActivity(Long tripId, Long activityId, Long userId) {
        return List.of();
    }

    /**
     * Commits the user's chosen restaurant or hotel for an activity slot, recalculates actual road travel
     * distances, and updates adjacent/subsequent schedule times accordingly.
     */
    default void choosePlaceForActivity(Long tripId, Long activityId, Long userId, PlaceChoiceOption chosen) {
    }

    /**
     * The owner reports that a restaurant / hotel of the last offer for this card has closed: the place is
     * stored as CLOSED_PERMANENTLY and is never offered again. Returns the place name.
     */
    default String reportClosedPlace(Long tripId, Long activityId, Long userId, String placeId) {
        throw new UnsupportedOperationException();
    }

    /** "Bỏ chọn": turns a meal / overnight card back into its generic form with the estimated price range. */
    default void clearPlaceForActivity(Long tripId, Long activityId, Long userId) {
    }
}

