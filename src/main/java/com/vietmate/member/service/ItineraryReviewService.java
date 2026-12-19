package com.vietmate.member.service;

import com.vietmate.member.dto.ReviewPage;

/** Group review of the itinerary (UC059, UC060, UC103, GBR-22). Owner: Bắc. */
public interface ItineraryReviewService {

    /** SCR-45: the latest round with its answers; an open round past 48 hours is closed first (GBR-22). */
    ReviewPage page(Long tripId, Long userId);

    /** UC103: the Trip Owner submits the itinerary; refused while it has Error-level issues (GBR-04). */
    void submit(Long tripId, Long ownerId);

    /** UC059: a member (not the owner) agrees. */
    void approve(Long tripId, Long userId);

    /** UC060: a member asks for changes with a reason of at most 500 characters. */
    void requestChanges(Long tripId, Long userId, String reason);
}
