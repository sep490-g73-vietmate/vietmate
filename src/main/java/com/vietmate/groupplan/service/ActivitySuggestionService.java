package com.vietmate.groupplan.service;

import com.vietmate.groupplan.dto.ApproveSuggestionForm;
import com.vietmate.groupplan.dto.CreateSuggestionForm;
import com.vietmate.groupplan.dto.SuggestionPageViewDto;

/**
 * Service for Trip Activity Suggestions (UC070, UC112, UC113; DR-30, DR-31, GBR-02).
 */
public interface ActivitySuggestionService {

    /**
     * Loads the SCR-27 page view model for an ACTIVE member of the trip.
     */
    SuggestionPageViewDto getSuggestionsPage(Long tripId, Long currentUserId);

    /**
     * Creates a new PENDING activity suggestion by an ACTIVE member (UC070, DR-30).
     */
    Long createSuggestion(Long tripId, Long currentUserId, CreateSuggestionForm form);

    /**
     * Approves a PENDING suggestion as the Trip Owner and adds it to the trip itinerary (UC112, DR-31, GBR-02).
     *
     * @return the ID of the newly created itinerary Activity
     */
    Long approveSuggestion(Long tripId, Long suggestionId, Long currentUserId, ApproveSuggestionForm form);

    /**
     * Rejects a PENDING suggestion as the Trip Owner (UC113, DR-31, GBR-02).
     */
    void rejectSuggestion(Long tripId, Long suggestionId, Long currentUserId);
}

