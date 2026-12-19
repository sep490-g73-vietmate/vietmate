package com.vietmate.place.dto;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.List;

/**
 * Place found on Google Maps.
 *
 * @param businessStatus OPERATIONAL, CLOSED_TEMPORARILY or CLOSED_PERMANENTLY (null when unknown)
 * @param openingPeriods regular opening hours; empty when Google has no hours for the place
 */
public record PlaceInfo(String placeId, String name, String address, LatLng location,
                        String businessStatus, List<OpeningPeriod> openingPeriods,
                        List<String> categories) {

    public PlaceInfo {
        openingPeriods = openingPeriods == null ? List.of() : List.copyOf(openingPeriods);
        categories = categories == null ? List.of() : List.copyOf(categories);
    }

    public PlaceInfo(String placeId, String name, String address, LatLng location,
                     String businessStatus, List<OpeningPeriod> openingPeriods) {
        this(placeId, name, address, location, businessStatus, openingPeriods, List.of());
    }

    public boolean closed() {
        return "CLOSED_PERMANENTLY".equals(businessStatus) || "CLOSED_TEMPORARILY".equals(businessStatus);
    }

    public boolean hasOpeningHours() {
        return !openingPeriods.isEmpty();
    }

    /** True when the place is open for the whole interval; unknown hours count as open. */
    public boolean isOpen(DayOfWeek day, LocalTime from, LocalTime to) {
        return !hasOpeningHours() || openingPeriods.stream().anyMatch(p -> p.covers(day, from, to));
    }
}
