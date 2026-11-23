package com.vietmate.notification.repository;

import com.vietmate.itinerary.entity.Trip;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

/**
 * Reads for JOB-03 (trip reminders): UPCOMING trips starting on a day and the ACTIVE members of a trip.
 * TODO(Bắc): move to itinerary / member service methods when they exist.
 */
public interface TripReminderQuery extends Repository<Trip, Long> {

    @Query("select t from Trip t where t.status = com.vietmate.itinerary.entity.TripStatus.UPCOMING and t.startDate = :day order by t.id")
    List<Trip> upcomingStartingOn(@Param("day") LocalDate day);

    @Query("select m.userId from TripMember m where m.tripId = :tripId and m.status = com.vietmate.member.entity.MemberStatus.ACTIVE")
    List<Long> activeMemberIds(@Param("tripId") Long tripId);
}
