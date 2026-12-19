package com.vietmate.history.service;

import com.vietmate.history.dto.*;

import java.util.List;

public interface HistoryService {

    List<TripHistoryDto> getTripHistory(String userEmail);

    TripHistoryDto getTripHistoryDetail(Long tripId, String userEmail);

    List<CompanionReviewDto> getCompanionReviews(Long tripId, String userEmail);

    CompanionReviewDto submitCompanionReview(Long tripId, String userEmail, CreateReviewRequest request);

    List<RecommendedTripDto> getRecommendedTrips();

    RecommendedTripDto shareRecommendedTrip(Long tripId, String userEmail, ShareRecommendedTripRequest request);

    void unshareRecommendedTrip(Long tripId, String userEmail);

    boolean isTripRecommended(Long tripId);

    /** True when the trip is shared as a recommended trip and not hidden by the Admin (UC117, UC118). */
    boolean isRecommendedVisible(Long tripId);

    /**
     * Account that owns the sample itineraries of database/sample_itineraries.sql. Nobody can sign in with it
     * (its password hash is not a BCrypt hash).
     */
    String SAMPLE_OWNER_USERNAME = "vietmate.official";
}
