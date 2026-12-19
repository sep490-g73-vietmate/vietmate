package com.vietmate.place.service;

import com.vietmate.place.dto.LatLng;
import com.vietmate.place.dto.PlaceDetail;
import com.vietmate.place.dto.PlaceSearchForm;
import com.vietmate.place.dto.PlaceSummary;
import com.vietmate.place.dto.RouteInfo;
import com.vietmate.place.dto.RouteMatrixElement;
import com.vietmate.place.dto.TravelMode;

import java.util.List;
import java.util.Optional;

/**
 * Place search, place details and routes for the pages (SCR-14, SCR-16, SCR-30).
 * When Google Maps fails, a {@link PlaceRuleException} is thrown: travel times are never guessed.
 */
public interface PlaceService {

    /** True when the server key is configured. */
    boolean available();

    /** @throws PlaceRuleException when the input is invalid or Google Maps is unavailable */
    List<PlaceSummary> search(PlaceSearchForm form);

    /**
     * @return empty when the place does not exist
     * @throws PlaceRuleException when the id is invalid or Google Maps is unavailable
     */
    Optional<PlaceDetail> details(String placeId);

    /**
     * @return empty when Google finds no route between the two points
     * @throws PlaceRuleException when a point is invalid or Google Maps is unavailable
     */
    Optional<RouteInfo> route(LatLng from, LatLng to, TravelMode mode);

    /**
     * Computes a distance/duration matrix across the given waypoints via Google Routes API (API-04).
     *
     * @throws PlaceRuleException when a point is invalid or Google Maps is unavailable
     */
    default List<RouteMatrixElement> routeMatrix(List<LatLng> waypoints, TravelMode mode) {
        return List.of();
    }
}
