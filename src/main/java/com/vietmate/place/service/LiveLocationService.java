package com.vietmate.place.service;

import com.vietmate.place.dto.MemberLocation;
import com.vietmate.place.dto.TripMapView;

import java.time.Duration;
import java.util.List;

/**
 * Route map and live location of a trip (SCR-30, GBR-12). Only ACTIVE members see the map; a position
 * can be shared only while the trip is ONGOING, and only the latest position of each member is kept.
 */
public interface LiveLocationService {

    /** A position older than this is shown as "no longer up to date". */
    Duration STALE_AFTER = Duration.ofMinutes(5);

    /** @throws org.springframework.security.access.AccessDeniedException when the viewer is not an ACTIVE member */
    TripMapView map(Long tripId, Long userId);

    /**
     * Saves the member's current position and turns sharing on.
     *
     * @throws PlaceRuleException when the trip is not ONGOING or the point is invalid
     */
    void share(Long tripId, Long userId, double latitude, double longitude);

    /** Turns sharing off; the position is no longer shown to anyone. */
    void stop(Long tripId, Long userId);

    /** Positions of the members who share, the viewer included. */
    List<MemberLocation> locations(Long tripId, Long userId);

    /** JOB-05: deletes positions that are switched off or belong to trips that are not ONGOING. */
    int purgeNotNeeded();
}
