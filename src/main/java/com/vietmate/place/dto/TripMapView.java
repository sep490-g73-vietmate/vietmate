package com.vietmate.place.dto;

import com.vietmate.itinerary.entity.TripStatus;

import java.time.LocalTime;
import java.util.List;

/**
 * Route map of a trip (SCR-30): the itinerary stops that have coordinates, in day and sequence order.
 *
 * @param liveAllowed  live location can be shared now (trip ONGOING, GBR-12)
 * @param sharing      the viewer currently shares their location
 * @param missingPoints stops without coordinates, which cannot be drawn
 */
public record TripMapView(Long tripId, String title, String destination, TripStatus status,
                          List<Stop> stops, int missingPoints, boolean liveAllowed, boolean sharing) {

    public record Stop(int dayNumber, int sequence, String name, String address,
                       double latitude, double longitude, LocalTime startTime, LocalTime endTime) {
    }
}
