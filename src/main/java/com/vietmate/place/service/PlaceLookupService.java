package com.vietmate.place.service;

import com.vietmate.place.dto.LatLng;
import com.vietmate.place.dto.PlaceInfo;
import com.vietmate.place.dto.TravelMode;

import java.util.Optional;
import java.util.OptionalInt;

/**
 * Real-world place data for other modules (the ai feasibility check uses it).
 * Other modules call this service, never the Maps clients directly.
 */
public interface PlaceLookupService {

    /** True when the Google Maps key is configured; without it the checks are skipped. */
    boolean available();

    /** Finds a place by name inside a destination. */
    Optional<PlaceInfo> findPlace(String name, String destination);

    /** Travel time in minutes, or empty when there is no route for this mode. */
    OptionalInt travelMinutes(LatLng from, LatLng to, TravelMode mode);
}
