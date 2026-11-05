package com.vietmate.itinerary.dto;

import com.vietmate.itinerary.entity.TripStatus;

import java.time.LocalDate;

/** The basic facts of a trip that other modules need (member: invitations, publish page). */
public record TripBrief(Long id, Long ownerId, String title, String destination, LocalDate startDate, LocalDate endDate,
                        TripStatus status, boolean published, int partySize) {
}
