package com.vietmate.discovery.service;

import com.vietmate.discovery.dto.DiscoveryViews;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Join requests (FE-05, SCR-23, SCR-24).
 * <ul>
 *   <li>A traveler asks to join a public trip that still has open slots; one PENDING request per trip.</li>
 *   <li>Only the Trip Owner accepts or rejects; accepting adds the member and takes one open slot.</li>
 *   <li>A request expires 72 hours after it was sent or when the trip starts (GBR-03, DR-16) and can then no
 *       longer be accepted.</li>
 *   <li>Taking the last open slot unpublishes the trip (DR-12).</li>
 * </ul>
 */
public interface JoinRequestService {

    /** @throws DiscoveryRuleException when the trip cannot be joined or a request is already waiting */
    Long send(Long tripId, Long userId, String message);

    void cancel(Long requestId, Long userId);

    List<DiscoveryViews.JoinRequestView> mine(Long userId);

    /** @throws org.springframework.security.access.AccessDeniedException when the user is not the Trip Owner */
    DiscoveryViews.TripRequests forTrip(Long tripId, Long ownerId);

    /**
     * UC109. REQUEST: APPROVED, ACTIVE member, one open place less and DRAFT -> UPCOMING in one transaction (DR-15);
     * SUGGESTION: APPROVED and an invitation for the suggested person (GBR-18). The request row is locked meanwhile.
     *
     * @return the name of the accepted person, for MSG90
     */
    String accept(Long tripId, Long requestId, Long ownerId);

    void reject(Long tripId, Long requestId, Long ownerId);

    /**
     * JOB-02 (GBR-03, DR-16): PENDING requests older than 72 hours at {@code now}, or of trips that have started, become
     * EXPIRED and their sender is told. One transaction per batch; a failed batch waits for the next run.
     *
     * @return how many requests expired
     */
    int expireOverdue(LocalDateTime now);
}
