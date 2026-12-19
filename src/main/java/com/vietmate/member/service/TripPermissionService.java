package com.vietmate.member.service;

import java.util.List;

/**
 * Trip-level permission checks used by every trip module (SDD III.1): a person sees a trip only as an ACTIVE member,
 * and only the Trip Owner changes the trip and its itinerary (GBR-02).
 */
public interface TripPermissionService {

    boolean isActiveMember(Long tripId, Long userId);

    boolean isOwner(Long tripId, Long userId);

    /** @throws org.springframework.security.access.AccessDeniedException when the user is not an ACTIVE member */
    void requireMember(Long tripId, Long userId);

    /** @throws org.springframework.security.access.AccessDeniedException when the user is not the ACTIVE Trip Owner */
    void requireOwner(Long tripId, Long userId);

    /** Ids of the trips and itineraries in which the user is an ACTIVE member (owned ones included). */
    List<Long> activeTripIds(Long userId);

    /** Number of ACTIVE members of a trip, the owner included. */
    long activeMemberCount(Long tripId);

    /** Registers the creator of a new itinerary as its Trip Owner. */
    void addOwner(Long tripId, Long userId);

    /** Makes the user an ACTIVE member; someone who left before gets the old row back (DR-06). */
    void addMember(Long tripId, Long userId);
}
