package com.vietmate.place.service;

import com.vietmate.place.dto.TravelMode;
import com.vietmate.place.dto.TripRouteView;

/**
 * Calculates and formats the day-by-day trip route and travel times between stops (UC058, SCR-16, FE-03).
 */
public interface TripRouteService {

    /**
     * Loads the stops of the requested day (or Day 1 when {@code dayNumber} is null)
     * and computes the route legs for the given transport {@code mode} (default {@link TravelMode#DRIVE}).
     */
    TripRouteView dayRoute(Long tripId, Long userId, Integer dayNumber, TravelMode mode);
}

